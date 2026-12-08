package io.github.antonmamontov.peasy.navigation.ide

import com.intellij.lang.cacheBuilder.DefaultWordsScanner
import com.intellij.lang.cacheBuilder.WordsScanner
import com.intellij.lang.findUsages.FindUsagesProvider
import com.intellij.openapi.util.Condition
import com.intellij.psi.PsiElement
import com.intellij.psi.tree.TokenSet
import io.github.antonmamontov.peasy.lang.PLexer
import io.github.antonmamontov.peasy.lang.PTokenTypes

class PFindUsagesProvider : FindUsagesProvider {
    override fun getWordsScanner(): WordsScanner =
        DefaultWordsScanner(PLexer(), TokenSet.create(PTokenTypes.IDENTIFIER), PTokenTypes.COMMENTS, PTokenTypes.STRINGS)

    override fun canFindUsagesFor(element: PsiElement): Boolean = element is PDeclarationLeaf

    override fun getHelpId(element: PsiElement): String? = null

    override fun getType(element: PsiElement): String =
        PNavigation.getInstance(element.project).declarationOf(element)?.kind?.displayName.orEmpty()

    override fun getDescriptiveName(element: PsiElement): String = element.text

    override fun getNodeText(element: PsiElement, useFullName: Boolean): String = element.text
}

class PRenameVeto : Condition<PsiElement> {
    override fun value(element: PsiElement): Boolean = element is PDeclarationLeaf
}
