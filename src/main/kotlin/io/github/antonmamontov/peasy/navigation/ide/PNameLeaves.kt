package io.github.antonmamontov.peasy.navigation.ide

import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementResolveResult
import com.intellij.psi.PsiNamedElement
import com.intellij.psi.PsiPolyVariantReferenceBase
import com.intellij.psi.PsiReference
import com.intellij.psi.ResolveResult
import com.intellij.psi.impl.source.resolve.ResolveCache
import com.intellij.psi.impl.source.tree.LeafPsiElement
import com.intellij.psi.search.LocalSearchScope
import com.intellij.psi.search.SearchScope
import com.intellij.psi.tree.IElementType
import com.intellij.util.IncorrectOperationException
import io.github.antonmamontov.peasy.navigation.DeclarationKind
import io.github.antonmamontov.peasy.navigation.parseFile

fun declarationNameOffsets(text: CharSequence): Set<Int> {
    val model = parseFile("", text.toString())
    return model.declarationsByToken.values
        .filter { it.kind != DeclarationKind.TEST }
        .mapTo(HashSet()) { model.source.tokens[it.token].start }
}

class PDeclarationLeaf(type: IElementType, text: CharSequence) : LeafPsiElement(type, text), PsiNamedElement {
    override fun getName(): String = text

    override fun setName(name: String): PsiElement = throw IncorrectOperationException("P declarations can't be renamed")

    override fun getUseScope(): SearchScope =
        if (PNavigation.getInstance(project).isFileLocal(this)) LocalSearchScope(containingFile) else super.getUseScope()
}

class PReferenceLeaf(type: IElementType, text: CharSequence) : LeafPsiElement(type, text) {
    private var cachedReference: PReference? = null

    override fun getReference(): PReference =
        cachedReference?.takeIf { it.element === this } ?: PReference(this).also { cachedReference = it }

    override fun getReferences(): Array<PsiReference> = arrayOf(reference)
}

class PReference(element: PReferenceLeaf) :
    PsiPolyVariantReferenceBase<PReferenceLeaf>(element, TextRange(0, element.textLength), true) {
    override fun multiResolve(incompleteCode: Boolean): Array<ResolveResult> =
        ResolveCache.getInstance(element.project).resolveWithCaching(this, Resolver, false, incompleteCode)

    private object Resolver : ResolveCache.PolyVariantResolver<PReference> {
        override fun resolve(reference: PReference, incompleteCode: Boolean): Array<ResolveResult> =
            PNavigation.getInstance(reference.element.project).definitions(reference.element)
                .map(::PsiElementResolveResult)
                .toTypedArray()
    }
}
