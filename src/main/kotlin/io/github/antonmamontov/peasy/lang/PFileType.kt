package io.github.antonmamontov.peasy.lang

import com.intellij.openapi.fileTypes.LanguageFileType
import com.intellij.openapi.vfs.VirtualFile
import javax.swing.Icon

object PFileType : LanguageFileType(PLanguage) {
    override fun getName(): String = "P"

    override fun getDescription(): String = "P language file"

    override fun getDefaultExtension(): String = "p"

    override fun getIcon(): Icon = PIcons.FILE
}

fun VirtualFile.isPFile(): Boolean = !isDirectory && extension == PFileType.defaultExtension
