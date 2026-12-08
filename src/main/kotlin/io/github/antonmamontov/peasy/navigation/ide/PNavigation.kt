package io.github.antonmamontov.peasy.navigation.ide

import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Key
import com.intellij.psi.PsiFile
import com.intellij.psi.util.CachedValue
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import io.github.antonmamontov.peasy.navigation.FileModel
import io.github.antonmamontov.peasy.navigation.parseFile

@Service(Service.Level.PROJECT)
class PNavigation(private val project: Project) {
    fun fileModel(file: PsiFile): FileModel =
        CachedValuesManager.getManager(project).getCachedValue(file, MODEL, {
            CachedValueProvider.Result.create(parseFile(file.viewProvider.virtualFile.path, file.text), file)
        }, false)

    companion object {
        private val MODEL = Key.create<CachedValue<FileModel>>("io.github.antonmamontov.peasy.navigation.model")

        fun getInstance(project: Project): PNavigation = project.service()
    }
}
