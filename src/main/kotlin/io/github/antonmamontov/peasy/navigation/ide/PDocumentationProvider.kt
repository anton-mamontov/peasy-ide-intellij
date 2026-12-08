package io.github.antonmamontov.peasy.navigation.ide

import com.intellij.lang.documentation.AbstractDocumentationProvider
import com.intellij.lang.documentation.DocumentationMarkup
import com.intellij.openapi.util.text.StringUtil
import com.intellij.psi.PsiElement

class PDocumentationProvider : AbstractDocumentationProvider() {
    override fun generateDoc(element: PsiElement?, originalElement: PsiElement?): String? {
        val description = describe(element) ?: return null
        return DocumentationMarkup.DEFINITION_START + StringUtil.escapeXmlEntities(description.code) +
            DocumentationMarkup.DEFINITION_END + DocumentationMarkup.CONTENT_START +
            StringUtil.escapeXmlEntities(description.note) + DocumentationMarkup.CONTENT_END
    }

    override fun getQuickNavigateInfo(element: PsiElement?, originalElement: PsiElement?): String? =
        describe(element)?.let { StringUtil.escapeXmlEntities(it.code) + "<br>" + StringUtil.escapeXmlEntities(it.note) }

    private fun describe(element: PsiElement?) =
        (element as? PDeclarationLeaf)?.let { PNavigation.getInstance(it.project).describe(it) }
}
