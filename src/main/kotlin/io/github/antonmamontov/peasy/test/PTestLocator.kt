package io.github.antonmamontov.peasy.test

import com.intellij.execution.Location
import com.intellij.execution.PsiLocation
import com.intellij.execution.lineMarker.RunLineMarkerContributor
import com.intellij.execution.testframework.sm.runner.SMTestLocator
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiManager
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.util.elementType
import io.github.antonmamontov.peasy.lang.PTokenTypes
import io.github.antonmamontov.peasy.lang.isPFile
import io.github.antonmamontov.peasy.run.PProjects

object PTestLocator : SMTestLocator {
    const val PROTOCOL = "p-test"
    private const val SEPARATOR = "::"

    fun url(projectFile: String, testName: String): String =
        "$PROTOCOL://${FileUtil.toSystemIndependentName(projectFile)}$SEPARATOR$testName"

    override fun getLocation(protocol: String, path: String, project: Project, scope: GlobalSearchScope): List<Location<*>> {
        if (protocol != PROTOCOL || SEPARATOR !in path) return emptyList()
        val testName = path.substringAfterLast(SEPARATOR)
        val projectFile = LocalFileSystem.getInstance().findFileByPath(path.substringBeforeLast(SEPARATOR)) ?: return emptyList()
        val directory = projectFile.parent ?: return emptyList()
        val psiManager = PsiManager.getInstance(project)
        val locations = mutableListOf<Location<*>>()
        VfsUtilCore.iterateChildrenRecursively(
            directory,
            { !it.isDirectory || it.name !in PProjects.GENERATED_DIRECTORIES },
            { file ->
                if (file.isPFile()) {
                    val psiFile = psiManager.findFile(file)
                    if (psiFile != null) {
                        PTestDeclarations.of(psiFile)
                            .filter { it.name == testName }
                            .mapNotNull { psiFile.findElementAt(it.nameRange.startOffset) }
                            .forEach { locations += PsiLocation.fromPsiElement(it) }
                    }
                }
                true
            },
        )
        return locations
    }
}

class PTestRunLineMarkerContributor : RunLineMarkerContributor(), DumbAware {
    override fun getInfo(element: PsiElement): Info? {
        if (element.elementType != PTokenTypes.KEYWORD || element.text != "test") return null
        val declaration = PTestDeclarations.at(element)?.takeIf { it.keywordOffset == element.textRange.startOffset } ?: return null
        val projectFile = element.containingFile.virtualFile?.let(PProjects::projectFileOf) ?: return null
        val icon = getTestStateIcon(PTestLocator.url(projectFile.path, declaration.name), element.project, false)
        return withExecutorActions(icon)
    }
}
