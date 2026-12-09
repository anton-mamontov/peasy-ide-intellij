package io.github.antonmamontov.peasy.navigation.ide

import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectRootModificationTracker
import com.intellij.openapi.util.Key
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.intellij.psi.search.FileTypeIndex
import com.intellij.psi.search.FilenameIndex
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.util.CachedValue
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import com.intellij.psi.util.PsiModificationTracker
import io.github.antonmamontov.peasy.lang.PFileType
import io.github.antonmamontov.peasy.navigation.Declaration
import io.github.antonmamontov.peasy.navigation.Description
import io.github.antonmamontov.peasy.navigation.FileModel
import io.github.antonmamontov.peasy.navigation.PResolver
import io.github.antonmamontov.peasy.navigation.PWorkspace
import io.github.antonmamontov.peasy.navigation.ProjectFile
import io.github.antonmamontov.peasy.navigation.Target
import io.github.antonmamontov.peasy.navigation.declarationTarget
import io.github.antonmamontov.peasy.navigation.isFileLocal
import io.github.antonmamontov.peasy.navigation.parseFile
import io.github.antonmamontov.peasy.run.PProjects

@Service(Service.Level.PROJECT)
class PNavigation(private val project: Project) {
    private val snapshot: CachedValue<Snapshot> = CachedValuesManager.getManager(project).createCachedValue {
        CachedValueProvider.Result.create(
            buildSnapshot(),
            PsiModificationTracker.getInstance(project),
            ProjectRootModificationTracker.getInstance(project),
        )
    }

    fun fileModel(file: PsiFile): FileModel =
        CachedValuesManager.getManager(project).getCachedValue(file, MODEL, {
            CachedValueProvider.Result.create(parseFile(file.viewProvider.virtualFile.path, file.text), file)
        }, false)

    fun definitions(element: PsiElement): List<PsiElement> = withModel(element.containingFile) { current, file ->
        current.resolver.definitions(file, element.textRange.startOffset).mapNotNull(current::elementAt)
    }

    fun describe(element: PsiElement): Description? = withModel(element.containingFile) { current, file ->
        current.resolver.describe(file, element.textRange.startOffset)
    }

    fun declarationOf(element: PsiElement): Declaration? {
        val file = fileModel(element.containingFile ?: return null)
        val offset = element.textRange.startOffset
        val index = file.source.identifierAt(offset)?.takeIf { file.source.tokens[it].start == offset } ?: return null
        return file.declarationsByToken[index]
    }

    fun isFileLocal(element: PsiElement): Boolean = declarationOf(element)?.let(::isFileLocal) ?: false

    fun symbols(): List<Declaration> = snapshot.value.resolver.symbols("")

    fun fileModels(): List<FileModel> = snapshot.value.workspace.files()

    fun elementOf(declaration: Declaration): PsiElement? = snapshot.value.elementAt(declarationTarget(declaration))

    private fun <T> withModel(psiFile: PsiFile, use: (Snapshot, FileModel) -> T): T {
        val file = fileModel(psiFile)
        val current = snapshot.value
        val seen = if (current.workspace.file(file.path) === file) current else current.with(file, psiFile.viewProvider.virtualFile)
        return use(seen, file)
    }

    private fun buildSnapshot(): Snapshot {
        val scope = GlobalSearchScope.projectScope(project)
        val psiManager = PsiManager.getInstance(project)
        val sources = FileTypeIndex.getFiles(PFileType, scope).filterNot(::isGenerated).sortedBy { it.path }
        val projects = FilenameIndex.getAllFilesByExt(project, PProjects.EXTENSION, scope).filterNot(::isGenerated)
            .mapNotNull { file -> psiManager.findViewProvider(file)?.let { ProjectFile(file.path, it.contents.toString()) } }
        val models = sources.mapNotNull { file -> psiManager.findFile(file)?.let(::fileModel) }
        return Snapshot(psiManager, models, projects, sources.associateBy { it.path })
    }

    private class Snapshot(
        private val psiManager: PsiManager,
        private val models: List<FileModel>,
        private val projects: List<ProjectFile>,
        private val files: Map<String, VirtualFile>,
    ) {
        val workspace = PWorkspace(models, projects)
        val resolver = PResolver(workspace)

        fun elementAt(target: Target): PsiElement? =
            files[target.file.path]?.let(psiManager::findFile)?.findElementAt(target.start)

        fun with(model: FileModel, file: VirtualFile): Snapshot =
            Snapshot(psiManager, models.filter { it.path != model.path } + model, projects, files + (model.path to file))
    }

    companion object {
        private val MODEL = Key.create<CachedValue<FileModel>>("io.github.antonmamontov.peasy.navigation.model")

        fun getInstance(project: Project): PNavigation = project.service()

        private fun isGenerated(file: VirtualFile): Boolean =
            generateSequence(file.parent) { it.parent }.any { it.name in PProjects.GENERATED_DIRECTORIES }
    }
}
