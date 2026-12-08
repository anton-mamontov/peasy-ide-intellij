package io.github.antonmamontov.peasy.navigation.ide

import com.intellij.ide.structureView.StructureViewBuilder
import com.intellij.ide.structureView.StructureViewModel
import com.intellij.ide.structureView.StructureViewModelBase
import com.intellij.ide.structureView.StructureViewTreeElement
import com.intellij.ide.structureView.TreeBasedStructureViewBuilder
import com.intellij.ide.util.treeView.smartTree.SortableTreeElement
import com.intellij.ide.util.treeView.smartTree.Sorter
import com.intellij.lang.PsiStructureViewFactory
import com.intellij.navigation.ItemPresentation
import com.intellij.openapi.editor.Editor
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import io.github.antonmamontov.peasy.navigation.Declaration
import io.github.antonmamontov.peasy.navigation.DeclarationKind
import io.github.antonmamontov.peasy.navigation.TypeNode

class PStructureViewFactory : PsiStructureViewFactory {
    override fun getStructureViewBuilder(psiFile: PsiFile): StructureViewBuilder = object : TreeBasedStructureViewBuilder() {
        override fun createStructureViewModel(editor: Editor?): StructureViewModel = PStructureViewModel(psiFile, editor)

        override fun isRootNodeShown(): Boolean = false
    }
}

class PStructureViewModel(private val file: PsiFile, editor: Editor?) :
    StructureViewModelBase(file, editor, PFileStructure(file)) {
    init {
        withSorters(Sorter.ALPHA_SORTER)
    }

    override fun getCurrentEditorElement(): Any? {
        val offset = editor?.caretModel?.offset ?: return null
        var found: Declaration? = null
        var candidates = PNavigation.getInstance(file.project).fileModel(file).globals.toList()
        while (true) {
            val enclosing = candidates.firstOrNull { offset in it.start..it.end } ?: break
            found = enclosing
            candidates = outlineChildren(enclosing)
        }
        return found?.let { file.findElementAt(it.file.source.tokens[it.token].start) }
    }
}

private class PFileStructure(private val file: PsiFile) : StructureViewTreeElement {
    override fun getValue(): Any = file

    override fun getPresentation(): ItemPresentation = file.presentation ?: PFilePresentation(file)

    override fun getChildren(): Array<StructureViewTreeElement> =
        PNavigation.getInstance(file.project).fileModel(file).globals
            .map { PDeclarationStructure(file, it) }
            .toTypedArray()

    override fun navigate(requestFocus: Boolean) = file.navigate(requestFocus)

    override fun canNavigate(): Boolean = file.canNavigate()

    override fun canNavigateToSource(): Boolean = file.canNavigateToSource()
}

private class PFilePresentation(private val file: PsiFile) : ItemPresentation {
    override fun getPresentableText(): String = file.name

    override fun getIcon(unused: Boolean) = file.getIcon(0)
}

private class PDeclarationStructure(private val file: PsiFile, private val declaration: Declaration) :
    StructureViewTreeElement, SortableTreeElement {
    private val element: PsiElement? = file.findElementAt(declaration.file.source.tokens[declaration.token].start)

    override fun getValue(): Any? = element

    override fun getPresentation(): ItemPresentation =
        PDeclarationPresentation(declaration, (declaration.modifiers + declaration.kind.displayName).joinToString(" "))

    override fun getChildren(): Array<StructureViewTreeElement> =
        outlineChildren(declaration).map { PDeclarationStructure(file, it) }.toTypedArray()

    override fun getAlphaSortKey(): String = declaration.name

    override fun navigate(requestFocus: Boolean) {
        element?.let { navigateTo(it, requestFocus) }
    }

    override fun canNavigate(): Boolean = element != null

    override fun canNavigateToSource(): Boolean = element != null

    override fun equals(other: Any?): Boolean = other is PDeclarationStructure && other.element == element

    override fun hashCode(): Int = element.hashCode()
}

private fun outlineChildren(declaration: Declaration): List<Declaration> = when (declaration.kind) {
    DeclarationKind.MACHINE, DeclarationKind.SPEC, DeclarationKind.ENUM -> declaration.members
    DeclarationKind.TYPE, DeclarationKind.EVENT -> (declaration.type as? TypeNode.Tuple)?.fields.orEmpty()
    else -> emptyList()
}
