package io.github.antonmamontov.peasy.lang

import com.intellij.lang.Language

object PLanguage : Language("P") {
    private fun readResolve(): Any = PLanguage

    override fun getDisplayName(): String = "P"
}
