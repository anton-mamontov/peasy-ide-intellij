package io.github.antonmamontov.peasy.navigation.ide

import com.intellij.navigation.ChooseByNameContributorEx
import com.intellij.navigation.ItemPresentation
import com.intellij.navigation.NavigationItem
import com.intellij.navigation.PsiElementNavigationItem
import com.intellij.psi.PsiElement
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.util.Processor
import com.intellij.util.indexing.FindSymbolParameters
import com.intellij.util.indexing.IdFilter
import io.github.antonmamontov.peasy.navigation.Declaration

class PGotoSymbolContributor : ChooseByNameContributorEx {
    override fun processNames(processor: Processor<in String>, scope: GlobalSearchScope, filter: IdFilter?) {
        val project = scope.project ?: return
        PNavigation.getInstance(project).symbols().map { it.name }.distinct().all(processor::process)
    }

    override fun processElementsWithName(
        name: String,
        processor: Processor<in NavigationItem>,
        parameters: FindSymbolParameters,
    ) {
        val navigation = PNavigation.getInstance(parameters.project)
        navigation.symbols()
            .filter { it.name == name }
            .mapNotNull { declaration -> navigation.elementOf(declaration)?.let { PSymbolItem(declaration, it) } }
            .all(processor::process)
    }
}

private class PSymbolItem(private val declaration: Declaration, private val element: PsiElement) : PsiElementNavigationItem {
    override fun getName(): String = declaration.name

    override fun getPresentation(): ItemPresentation {
        val file = element.containingFile.name
        return PDeclarationPresentation(declaration, declaration.container?.let { "${it.name} in $file" } ?: file)
    }

    override fun getTargetElement(): PsiElement = element

    override fun navigate(requestFocus: Boolean) = navigateTo(element, requestFocus)

    override fun canNavigate(): Boolean = true

    override fun canNavigateToSource(): Boolean = true
}
