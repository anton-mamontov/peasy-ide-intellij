package io.github.antonmamontov.peasy.navigation.ide

import com.intellij.icons.AllIcons
import com.intellij.ide.util.PsiNavigationSupport
import com.intellij.navigation.ItemPresentation
import com.intellij.psi.PsiElement
import io.github.antonmamontov.peasy.navigation.Declaration
import io.github.antonmamontov.peasy.navigation.DeclarationKind
import javax.swing.Icon

val DeclarationKind.displayName: String
    get() = if (this == DeclarationKind.ENUM_VALUE) "enum value" else label

val DeclarationKind.icon: Icon
    get() = when (this) {
        DeclarationKind.MACHINE -> AllIcons.Nodes.Class
        DeclarationKind.SPEC -> AllIcons.Nodes.AbstractClass
        DeclarationKind.INTERFACE -> AllIcons.Nodes.Interface
        DeclarationKind.MODULE -> AllIcons.Nodes.Module
        DeclarationKind.EVENT, DeclarationKind.EVENTSET -> AllIcons.Nodes.Annotationtype
        DeclarationKind.TYPE -> AllIcons.Nodes.Type
        DeclarationKind.ENUM -> AllIcons.Nodes.Enum
        DeclarationKind.ENUM_VALUE, DeclarationKind.PARAM -> AllIcons.Nodes.Constant
        DeclarationKind.FUNCTION -> AllIcons.Nodes.Function
        DeclarationKind.TEST -> AllIcons.Nodes.Test
        DeclarationKind.STATE -> AllIcons.Nodes.Tag
        DeclarationKind.VARIABLE, DeclarationKind.FIELD -> AllIcons.Nodes.Field
        DeclarationKind.PARAMETER -> AllIcons.Nodes.Parameter
        DeclarationKind.LOCAL -> AllIcons.Nodes.Variable
    }

fun navigateTo(element: PsiElement, requestFocus: Boolean) {
    val file = element.containingFile?.virtualFile ?: return
    PsiNavigationSupport.getInstance().createNavigatable(element.project, file, element.textRange.startOffset)
        .navigate(requestFocus)
}

class PDeclarationPresentation(private val declaration: Declaration, private val location: String?) : ItemPresentation {
    override fun getPresentableText(): String = declaration.name

    override fun getLocationString(): String? = location

    override fun getIcon(unused: Boolean): Icon = declaration.kind.icon
}
