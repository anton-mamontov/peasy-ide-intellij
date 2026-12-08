package io.github.antonmamontov.peasy.lang

import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.Annotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.editor.colors.TextAttributesKey
import com.intellij.openapi.project.DumbAware
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.psi.util.elementType

class PHighlightingAnnotator : Annotator, DumbAware {
    override fun annotate(element: PsiElement, holder: AnnotationHolder) {
        if (element.elementType != PTokenTypes.IDENTIFIER) return
        val color = colorOf(element) ?: return
        holder.newSilentAnnotation(HighlightSeverity.INFORMATION).textAttributes(color).create()
    }

    private fun colorOf(identifier: PsiElement): TextAttributesKey? {
        val previous = PsiTreeUtil.skipWhitespacesAndCommentsBackward(identifier)
        if (previous.elementType == PTokenTypes.KEYWORD) {
            KEYWORD_COLORS[previous!!.text]?.let { return it }
        }
        val next = PsiTreeUtil.skipWhitespacesAndCommentsForward(identifier)
        return if (next.elementType == PTokenTypes.LPAREN) PColors.FUNCTION_CALL else null
    }

    private companion object {
        val KEYWORD_COLORS: Map<String, TextAttributesKey> = mapOf(
            "machine" to PColors.MACHINE_NAME,
            "spec" to PColors.MACHINE_NAME,
            "interface" to PColors.MACHINE_NAME,
            "new" to PColors.MACHINE_NAME,
            "type" to PColors.TYPE_NAME,
            "enum" to PColors.TYPE_NAME,
            "fun" to PColors.FUNCTION_DECLARATION,
            "test" to PColors.FUNCTION_DECLARATION,
            "state" to PColors.STATE_NAME,
            "goto" to PColors.STATE_NAME,
            "event" to PColors.EVENT_NAME,
        )
    }
}
