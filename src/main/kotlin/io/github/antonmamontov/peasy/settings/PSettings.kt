package io.github.antonmamontov.peasy.settings

import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project

@Service(Service.Level.PROJECT)
@State(name = "PeasyProjectSettings", storages = [Storage("peasy.xml")])
class PProjectSettings : SimplePersistentStateComponent<PProjectSettings.Settings>(Settings()) {
    class Settings : BaseState() {
        var schedules by property(DEFAULT_SCHEDULES)
        var checkArguments by string("")
        var compileOnSave by property(true)
    }

    companion object {
        const val DEFAULT_SCHEDULES = 1000

        fun getInstance(project: Project): PProjectSettings = project.service()
    }
}

@Service(Service.Level.APP)
@State(name = "PeasyApplicationSettings", storages = [Storage("peasy.xml")])
class PApplicationSettings : SimplePersistentStateComponent<PApplicationSettings.Settings>(Settings()) {
    class Settings : BaseState() {
        var pExecutablePath by string("")
    }

    companion object {
        fun getInstance(): PApplicationSettings = service()
    }
}
