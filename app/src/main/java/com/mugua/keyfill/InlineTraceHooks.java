package com.mugua.keyfill;

import java.lang.reflect.Method;
import java.util.List;

/**
 * 定点追踪（诊断版专用，前缀 trace2:，全部在 system_server 侧）。
 *
 * WeTypeInline v1.1.0 真机定案：渲染服务替换已生效、Session 越过
 * 旧断点，但系统始终不向输入法下发 onCreateInlineSuggestionsRequest。
 * AOSP 路径上未打点的正是这一段：
 * Session → AutofillInlineSessionController → IMMS
 * .onCreateInlineSuggestionsRequest → InputMethodBindingController
 * → AutofillSuggestionsController（判定后才转发）→ IME。
 * 本类把这一段逐跳埋点，一轮真机日志定死断点。全部反射枚举、
 * 独立 try/catch，失败只打日志，绝不让异常逃逸进系统进程。
 */
final class InlineTraceHooks {
    private InlineTraceHooks() {
    }

    private static void hookCallLog(AutofillModule module, Method method, String label) {
        module.hook(method).intercept(chain -> {
            AutofillModule.log("trace2: " + label + " called");
            return chain.proceed();
        });
    }

    private static int hookAllCallLogs(AutofillModule module, Class<?> type, String methodName,
            String label) {
        List<Method> methods = RenderServiceRedirect.methodsNamed(type, methodName);
        for (Method method : methods) {
            hookCallLog(module, method, label);
        }
        return methods.size();
    }

    /** AutofillSuggestionsController：IMMS 侧的转发判定点。 */
    static void installAutofillSuggestionsController(AutofillModule module,
            ClassLoader systemLoader) {
        try {
            Class<?> controller = Class.forName(
                    "com.android.server.inputmethod.AutofillSuggestionsController",
                    false, systemLoader);
            int a = hookAllCallLogs(module, controller, "onCreateInlineSuggestionsRequest",
                    "ASC.onCreateInlineSuggestionsRequest");
            int b = hookAllCallLogs(module, controller, "performOnCreateInlineSuggestionsRequest",
                    "ASC.performOnCreateInlineSuggestionsRequest");
            int c = 0;
            for (Method method : RenderServiceRedirect.methodsNamed(controller,
                    "isInlineSuggestionsEnabled")) {
                module.hook(method).intercept(chain -> {
                    Object result = chain.proceed();
                    AutofillModule.log("trace2: ASC.isInlineSuggestionsEnabled -> " + result);
                    return result;
                });
                c++;
            }
            AutofillModule.log("trace2: ASC hooks ready (create=" + a + ", perform=" + b
                    + ", enabled=" + c + ")");
        } catch (Throwable failure) {
            AutofillModule.log("trace2: ASC hooks unavailable: " + failure);
        }
    }

    /** AutofillInlineSuggestionsRequestSession：填充会话侧的请求发起点与回调。 */
    static void installRequestSession(AutofillModule module, ClassLoader systemLoader) {
        try {
            Class<?> session = Class.forName(
                    "com.android.server.autofill.AutofillInlineSuggestionsRequestSession",
                    false, systemLoader);
            int a = hookAllCallLogs(module, session, "onCreateInlineSuggestionsRequestLocked",
                    "ReqSession.onCreateInlineSuggestionsRequestLocked");
            int callbacks = 0;
            int callbackClasses = 0;
            for (Class<?> inner : session.getDeclaredClasses()) {
                if (!inner.getSimpleName().contains("InlineSuggestions")) {
                    continue;
                }
                callbackClasses++;
                for (Method method : inner.getDeclaredMethods()) {
                    if (method.getName().equals("onInlineSuggestionsUnsupported")
                            || method.getName().equals("onInlineSuggestionsRequest")) {
                        hookCallLog(module, method,
                                inner.getSimpleName() + "." + method.getName());
                        callbacks++;
                    }
                }
            }
            AutofillModule.log("trace2: ReqSession hooks ready (locked=" + a
                    + ", callbackClasses=" + callbackClasses + ", callbacks=" + callbacks + ")");
        } catch (Throwable failure) {
            AutofillModule.log("trace2: ReqSession hooks unavailable: " + failure);
        }
    }

    /** InputMethodManagerService 及其内部类：binder 侧的请求入口。 */
    static void installImms(AutofillModule module, ClassLoader systemLoader) {
        try {
            Class<?> imms = Class.forName(
                    "com.android.server.inputmethod.InputMethodManagerService",
                    false, systemLoader);
            int n = hookAllCallLogs(module, imms, "onCreateInlineSuggestionsRequest",
                    "IMMS.onCreateInlineSuggestionsRequest");
            for (Class<?> inner : imms.getDeclaredClasses()) {
                n += hookAllCallLogs(module, inner, "onCreateInlineSuggestionsRequest",
                        "IMMS$" + inner.getSimpleName() + ".onCreateInlineSuggestionsRequest");
            }
            AutofillModule.log("trace2: IMMS hooks ready (" + n + ")");
        } catch (Throwable failure) {
            AutofillModule.log("trace2: IMMS hooks unavailable: " + failure);
        }
    }

    /** RemoteInlineSuggestionRenderService：渲染信息查询点。 */
    static void installRenderServiceInfo(AutofillModule module, ClassLoader systemLoader) {
        try {
            Class<?> renderService = Class.forName(
                    "com.android.server.autofill.RemoteInlineSuggestionRenderService",
                    false, systemLoader);
            int n = hookAllCallLogs(module, renderService, "getInlineSuggestionsRendererInfo",
                    "RenderService.getInlineSuggestionsRendererInfo");
            AutofillModule.log("trace2: RenderService info hooks ready (" + n + ")");
        } catch (Throwable failure) {
            AutofillModule.log("trace2: RenderService info hooks unavailable: " + failure);
        }
    }
}
