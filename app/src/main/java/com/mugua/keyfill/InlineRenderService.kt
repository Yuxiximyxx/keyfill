package com.mugua.keyfill

import android.service.autofill.InlinePresentation
import android.service.autofill.InlineSuggestionRenderService
import android.util.Log
import android.view.View
import androidx.autofill.inline.Renderer

/**
 * 内联建议渲染服务：补上 MagicOS 缺失的那块拼图（移植自 WeTypeInline v1.1.0）。
 *
 * AOSP 的内联填充链条里，建议芯片的画面由一个独立的
 * InlineSuggestionRenderService 渲染成 Surface 再交给输入法贴进
 * 候选条；系统只在「系统共享服务包」里找这个服务，MagicOS 的
 * 共享服务包没提供它，于是系统侧判定内联不可用、会话直接走
 * 下拉（WeTypeInline v1.0.3 追踪日志定案）。本服务按 AOSP
 * ExtServices 参考实现同款做法：用 androidx 的 Renderer 把填充
 * 服务给的 Slice 渲染成 View，宿主、点击与填充仍由框架自理，
 * 本服务不碰凭据。
 *
 * 系统侧由 RenderServiceRedirect 把组件解析重定向到本服务
 * （RemoteInlineSuggestionRenderService.getServiceComponentName，
 * 仅原解析为 null 时才替换）。
 * 基类 InlineSuggestionRenderService 是 @SystemApi，编译靠
 * app/stubs/hidden-api-stubs.jar 的签名桩，运行时用框架真类。
 */
class InlineRenderService : InlineSuggestionRenderService() {

    override fun onRenderSuggestion(
        presentation: InlinePresentation, width: Int, height: Int,
    ): View? {
        return try {
            Renderer.render(
                this, presentation.slice,
                presentation.inlinePresentationSpec.style,
            )
        } catch (t: Throwable) {
            Log.e(TAG, "render suggestion failed", t)
            null
        }
    }

    companion object {
        private const val TAG = "KeyFillRender"
    }
}
