package io.github.antonmamontov.peasy.navigation

import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

class ProjectIndex(
    val files: List<FileModel>,
    val paths: Set<String>,
    val globals: Map<String, List<Declaration>>,
    val fields: Map<String, List<Declaration>>,
    val tuples: List<TupleType>,
)

data class ProjectFile(val path: String, val text: String)

private class PProject(val path: Path, val root: Path, val inputs: List<Path>, val includes: List<Path>)

class PWorkspace(files: Collection<FileModel>, projectFiles: Collection<ProjectFile>) {
    private val models: Map<String, FileModel> = files.associateByTo(sortedMapOf()) { it.path }
    private val projects: List<PProject> =
        projectFiles.mapNotNull(::parseProject).sortedByDescending { it.root.toString().length }
    private val indexes = ConcurrentHashMap<Path, ProjectIndex>()

    fun paths(): List<String> = models.keys.toList()

    fun file(path: String): FileModel? = models[path]

    fun files(): List<FileModel> = models.values.toList()

    fun index(path: String): ProjectIndex {
        val project = projectOf(path)
        return indexes.getOrPut(project?.path ?: NO_PROJECT) {
            val visible = project?.let { visibleFolders(it, mutableSetOf()) }
            buildIndex(
                files().filter { candidate ->
                    if (visible == null) projectOf(candidate.path) == null else visible.any { isWithin(candidate.path, it) }
                },
            )
        }
    }

    fun filesSeeing(path: String): List<FileModel> = files().filter { path in index(it.path).paths }

    private fun projectOf(path: String): PProject? = projects.firstOrNull { isWithin(path, it.root) }

    private fun visibleFolders(project: PProject, seen: MutableSet<Path>): List<Path> {
        if (!seen.add(project.path)) return emptyList()
        val included = project.includes.flatMap { include ->
            val target = projects.firstOrNull { it.path == include }
            if (target == null) listOfNotNull(include.parent) else visibleFolders(target, seen)
        }
        return listOf(project.root) + project.inputs + included
    }

    private companion object {
        val NO_PROJECT: Path = Path.of("")
    }
}

private fun parseProject(projectFile: ProjectFile): PProject? = try {
    val path = Path.of(projectFile.path).normalize()
    val root = path.parent ?: Path.of("")
    fun resolved(tag: String): List<Path> =
        Regex("<$tag>\\s*([^<]*?)\\s*</$tag>").findAll(projectFile.text)
            .mapNotNull { match -> resolveOrNull(root, match.groupValues[1]) }
            .toList()
    PProject(path, root, resolved("PFile"), resolved("IncludeProject"))
} catch (_: InvalidPathException) {
    null
}

private fun resolveOrNull(root: Path, relative: String): Path? = try {
    root.resolve(relative).normalize()
} catch (_: InvalidPathException) {
    null
}

private fun isWithin(path: String, folder: Path): Boolean = try {
    Path.of(path).startsWith(folder)
} catch (_: InvalidPathException) {
    false
}

private fun buildIndex(files: List<FileModel>): ProjectIndex {
    val globals = linkedMapOf<String, MutableList<Declaration>>()
    val fields = linkedMapOf<String, MutableList<Declaration>>()
    val tuples = mutableListOf<TupleType>()
    for (file in files) {
        for (declaration in file.globals) {
            globals.getOrPut(declaration.name) { mutableListOf() }.add(declaration)
            if (declaration.kind == DeclarationKind.ENUM) {
                declaration.members.forEach { globals.getOrPut(it.name) { mutableListOf() }.add(it) }
            }
        }
        file.fields.forEach { fields.getOrPut(it.name) { mutableListOf() }.add(it) }
        tuples.addAll(file.tuples)
    }
    return ProjectIndex(files, files.mapTo(HashSet()) { it.path }, globals, fields, tuples)
}
