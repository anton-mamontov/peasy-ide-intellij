package io.github.antonmamontov.peasy.visualizer

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.intellij.openapi.editor.colors.EditorColorsManager
import com.intellij.openapi.util.text.StringUtil
import com.intellij.ui.JBColor
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import java.awt.Color
import java.nio.file.Files
import java.nio.file.Path
import javax.swing.UIManager

object ShiVizPage {
    const val TRACES_PLACEHOLDER = "@@PEASY_TRACES@@"
    private const val ROOT = "/visualizer/"
    private val SCRIPT = Regex("""<script(?: type="text/javascript")? src="(js/[^"]+)"></script>""")
    private val STYLESHEET = Regex("""<link href="(css/[^"]+)" type="text/css" rel="stylesheet">""")

    fun html(tracesJson: String, theme: Map<String, String>): String {
        val styled = STYLESHEET.replace(resource("shiviz.html")) { "<style>\n${resource(it.groupValues[1])}\n</style>" }
        val scripted = SCRIPT.replace(styled) { "<script type=\"text/javascript\">\n${resource(it.groupValues[1])}\n</script>" }
        return scripted
            .replaceFirst("</head>", "<style>\n${themeStyle(theme)}\n</style>\n</head>")
            .replace(TRACES_PLACEHOLDER, StringUtil.escapeXmlEntities(tracesJson))
    }

    fun themeStyle(variables: Map<String, String>): String =
        variables.entries.joinToString("\n", ":root {\n", "\n}") { (name, value) -> "  $name: $value;" }

    private fun resource(path: String): String =
        ShiVizPage::class.java.getResourceAsStream(ROOT + path)?.use { String(it.readAllBytes(), Charsets.UTF_8) }
            ?: error("The visualizer resource $path is missing")
}

object PTraces {
    fun json(files: List<Path>): String {
        val traces = JsonArray()
        for (file in files) {
            val trace = JsonObject()
            trace.addProperty("traceName", file.fileName.toString().substringBefore('.'))
            trace.add("trace", withoutNulls(JsonParser.parseString(Files.readString(file))))
            traces.add(trace)
        }
        return traces.toString()
    }

    private fun withoutNulls(element: JsonElement): JsonElement = when {
        element.isJsonNull -> JsonPrimitive("null")
        element.isJsonArray -> JsonArray().also { copy -> element.asJsonArray.forEach { copy.add(withoutNulls(it)) } }
        element.isJsonObject -> JsonObject().also { copy ->
            element.asJsonObject.entrySet().forEach { (key, value) -> copy.add(key, withoutNulls(value)) }
        }
        else -> element
    }
}

object ShiVizTheme {
    fun current(): Map<String, String> {
        val scheme = EditorColorsManager.getInstance().globalScheme
        val font = UIUtil.getLabelFont()
        val foreground = UIUtil.getLabelForeground()
        val inputBackground = UIUtil.getTextFieldBackground()
        return linkedMapOf(
            "--vscode-editor-background" to css(scheme.defaultBackground),
            "--vscode-editor-foreground" to css(scheme.defaultForeground),
            "--vscode-editor-font-family" to quoted(scheme.editorFontName),
            "--vscode-editor-font-size" to "${scheme.editorFontSize}px",
            "--vscode-foreground" to css(foreground),
            "--vscode-font-family" to quoted(font.family),
            "--vscode-font-size" to "${font.size}px",
            "--vscode-font-weight" to "normal",
            "--vscode-input-background" to css(inputBackground),
            "--vscode-input-foreground" to css(UIUtil.getTextFieldForeground()),
            "--vscode-input-border" to css(JBColor.border()),
            "--vscode-input-placeholderForeground" to css(UIUtil.getContextHelpForeground()),
            "--vscode-dropdown-background" to css(inputBackground),
            "--vscode-dropdown-listBackground" to css(inputBackground),
            "--vscode-focusBorder" to css(JBUI.CurrentTheme.Focus.focusColor()),
            "--vscode-textLink-foreground" to css(JBUI.CurrentTheme.Link.Foreground.ENABLED),
            "--vscode-textLink-activeForeground" to css(JBUI.CurrentTheme.Link.Foreground.HOVERED),
            "--vscode-button-background" to css(JBUI.CurrentTheme.Button.defaultButtonColorStart()),
            "--vscode-button-foreground" to css(UIManager.getColor("Button.default.foreground") ?: Color.WHITE),
            "--vscode-button-hoverBackground" to css(JBUI.CurrentTheme.Button.defaultButtonColorEnd()),
            "--vscode-button-secondaryBackground" to css(JBUI.CurrentTheme.Button.buttonColorStart()),
            "--vscode-button-secondaryForeground" to css(foreground),
            "--vscode-button-secondaryHoverBackground" to css(JBUI.CurrentTheme.ActionButton.hoverBackground()),
        )
    }

    private fun css(color: Color): String = "#%02x%02x%02x".format(color.red, color.green, color.blue)

    private fun quoted(family: String): String = "\"${family.replace("\"", "")}\""
}
