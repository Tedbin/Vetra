package dev.tedbin.vetra.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Enforces Vetra Architecture Blueprint v2.5 module topology, encapsulation & dual-layer network allowlist:
 * 1. Network allowlist Layer 1 (all non-test variant *CompileClasspath + *Api exposure check):
 *    Only :feature:steam, :core:icon-loader, :core:dal-verifier may reference okhttp/ktor on compileClasspath,
 *    and they must NEVER expose network libraries via `*Api`.
 * 2. Network allowlist Layer 2 (all non-test variant *RuntimeClasspath ResolvedDependencyResult path check):
 *    Pure domain/offline modules must have ZERO okhttp/ktor in runtimeClasspath;
 *    any other module (e.g. :app) may only receive okhttp/ktor transitively via one of the 3 allowlisted modules.
 * 3. Module & layer isolation:
 *    - :core:model and :core:vault-api must remain pure Kotlin JVM (zero Android/Compose/JNA).
 *    - ONLY :app may depend on :core:vault-native.
 *    - Domain modules must not apply Compose plugin or depend on Compose (compile/runtime),
 *      :core:designsystem, :core:navigation, :core:icon-loader, or :feature:*.
 *    - :feature:* modules must not depend on each other (sole exception: :feature:passkey -> :feature:passkey-hardware).
 * 4. Library encapsulation:
 *    - dev.chrisbanes.haze* is encapsulated strictly inside :core:designsystem (never exposed via *Api or compiled elsewhere).
 *    - com.slack.circuit:circuit-overlay is encapsulated strictly inside :core:navigation (never exposed via *Api or compiled elsewhere).
 * 5. Non-UI file length guard (declarative Compose UI files exempt per docs/UI_DESIGN_SPEC.md):
 *    - Non-UI Kotlin source files under non-test source sets of :app, :core:navigation, and :feature:*
 *      must be <= 450 lines.
 *    - Declarative Compose UI files (:core:designsystem, or any .kt file using @Composable / androidx.compose.*)
 *      are exempt so cohesive UI layout, theming, and motion choreography are never artificially fragmented.
 */
class VetraArchitectureGuardPlugin : Plugin<Project> {

    override fun apply(rootProject: Project) {
        val aggregateTask = rootProject.tasks.register("verifyModuleDependencies") {
            group = "verification"
            description = "Verifies Vetra dual-layer network allowlist, module topology, encapsulation, and UI line limits."
        }

        rootProject.subprojects {
            val sub = this
            val path = sub.path

            val moduleTask = sub.tasks.register(
                "verifyModuleDependencies",
                VerifyModuleDependenciesTask::class.java,
            ) {
                group = "verification"
                description = "Verifies Vetra architecture constraints for $path."
                modulePath.set(path)
                if (ArchitectureGuardRules.requiresUiLineLimit(path)) {
                    uiKotlinFiles.from(
                        sub.fileTree("src") {
                            include("*/kotlin/**/*.kt", "*/java/**/*.kt")
                            exclude("test/**", "androidTest/**", "*Test/**")
                        },
                    )
                }
            }

            sub.configurations
                .matching { it.isCanBeResolved && ArchitectureGuardRules.isNonTestCompileClasspath(it.name) }
                .configureEach {
                    val configName = name
                    val violationsProvider = incoming.resolutionResult.rootComponent.map { root ->
                        ArchitectureGuardRules.checkCompileClasspath(
                            modulePath = path,
                            configName = configName,
                            root = root,
                        )
                    }
                    moduleTask.configure {
                        precomputedViolations.addAll(violationsProvider)
                    }
                }

            sub.configurations
                .matching { it.isCanBeResolved && ArchitectureGuardRules.isNonTestRuntimeClasspath(it.name) }
                .configureEach {
                    val configName = name
                    val violationsProvider = incoming.resolutionResult.rootComponent.map { root ->
                        ArchitectureGuardRules.checkRuntimeClasspath(
                            modulePath = path,
                            configName = configName,
                            root = root,
                        )
                    }
                    moduleTask.configure {
                        precomputedViolations.addAll(violationsProvider)
                    }
                }

            sub.afterEvaluate {
                val staticViolations = ArchitectureGuardRules.checkPluginsAndDeclaredDependencies(sub)
                moduleTask.configure {
                    precomputedViolations.addAll(staticViolations)
                }
            }

            sub.tasks.matching { it.name == "check" }.configureEach {
                dependsOn(moduleTask)
            }
            aggregateTask.configure { dependsOn(moduleTask) }
        }
    }
}

abstract class VerifyModuleDependenciesTask : DefaultTask() {

    @get:Input
    abstract val modulePath: Property<String>

    @get:Input
    abstract val precomputedViolations: ListProperty<String>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val uiKotlinFiles: ConfigurableFileCollection

    @TaskAction
    fun verify() {
        val path = modulePath.get()
        val violations = mutableListOf<String>()
        violations += precomputedViolations.get()

        uiKotlinFiles.files
            .asSequence()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { it.path }
            .forEach { ktFile ->
                val lines = ktFile.readLines()
                if (ArchitectureGuardRules.isExemptComposeUiFile(path, lines)) {
                    return@forEach
                }
                val lineCount = lines.size
                if (lineCount > 450) {
                    val normalized = ktFile.invariantSeparatorsPath
                    val displayPath = normalized.substringAfter("/src/", ktFile.name)
                    violations += "Non-UI file line-count violation ($lineCount > 450): $path/src/$displayPath"
                }
            }

        if (violations.isNotEmpty()) {
            throw GradleException(
                "Vetra architecture guard failed for $path with ${violations.size} violation(s):\n" +
                    violations.distinct().joinToString("\n") { " - $it" },
            )
        }
    }
}

internal object ArchitectureGuardRules {

    private val networkAllowlist = setOf(
        ":feature:steam",
        ":core:icon-loader",
        ":core:dal-verifier",
    )

    private val zeroNetworkRuntimeModules = setOf(
        ":core:model",
        ":core:vault-api",
        ":core:vault-native",
        ":core:storage-saf",
        ":core:session",
        ":core:navigation",
        ":core:designsystem",
        ":feature:dedup",
        ":feature:settings",
    )

    private val pureJvmModules = setOf(
        ":core:model",
        ":core:vault-api",
    )

    private val domainModules = setOf(
        ":core:model",
        ":core:vault-api",
        ":core:vault-native",
        ":core:storage-saf",
        ":core:dal-verifier",
        ":core:session",
        ":feature:passkey-hardware",
    )

    private val uiLineLimitModules = setOf(
        ":app",
        ":core:designsystem",
        ":core:navigation",
    )

    private val allowedFeatureEdges = setOf(
        ":feature:passkey" to ":feature:passkey-hardware",
    )

    private val networkGroupPrefixes = listOf(
        "com.squareup.okhttp3",
        "io.ktor",
    )

    fun requiresUiLineLimit(modulePath: String): Boolean =
        modulePath != ":core:designsystem" &&
            (modulePath.startsWith(":feature:") || modulePath in uiLineLimitModules)

    fun isExemptComposeUiFile(modulePath: String, lines: List<String>): Boolean {
        if (modulePath == ":core:designsystem") return true
        return lines.any { line ->
            val trimmed = line.trimStart()
            trimmed.startsWith("import androidx.compose.") || trimmed.contains("@Composable")
        }
    }

    fun isNonTestCompileClasspath(name: String): Boolean {
        if (isTestConfig(name)) return false
        return name == "compileClasspath" || name.endsWith("CompileClasspath")
    }

    fun isNonTestRuntimeClasspath(name: String): Boolean {
        if (isTestConfig(name)) return false
        return name == "runtimeClasspath" || name.endsWith("RuntimeClasspath")
    }

    fun checkPluginsAndDeclaredDependencies(sub: Project): List<String> {
        val path = sub.path
        val violations = mutableListOf<String>()

        if (path in pureJvmModules) {
            if (sub.plugins.hasPlugin("com.android.library") || sub.plugins.hasPlugin("com.android.application")) {
                violations += "Pure-JVM module $path must not apply Android Gradle Plugin"
            }
        }
        if (path in domainModules && sub.plugins.hasPlugin("org.jetbrains.kotlin.plugin.compose")) {
            violations += "Domain module $path must not apply Compose compiler plugin"
        }

        sub.configurations
            .filter { isNonTestDeclaredConfig(it.name) }
            .forEach { cfg ->
                val apiConfig = isApiConfig(cfg.name)

                cfg.dependencies.withType(ProjectDependency::class.java).forEach { dep ->
                    val targetPath = dep.path

                    if (targetPath == ":core:vault-native" && path != ":app") {
                        violations += "Forbidden :core:vault-native dependency in $path (${cfg.name}); only :app may assemble :core:vault-native"
                    }
                    if (path.startsWith(":feature:") && targetPath.startsWith(":feature:")) {
                        if ((path to targetPath) !in allowedFeatureEdges) {
                            violations += "Forbidden cross-feature dependency (${cfg.name}): $path -> $targetPath"
                        }
                    }
                    if (path in domainModules &&
                        (targetPath == ":core:designsystem" ||
                            targetPath == ":core:navigation" ||
                            targetPath == ":core:icon-loader" ||
                            targetPath.startsWith(":feature:"))
                    ) {
                        violations += "Domain module $path must not depend on $targetPath (${cfg.name})"
                    }
                }

                cfg.dependencies.forEach { dep ->
                    val group = dep.group.orEmpty()
                    val name = dep.name
                    if (path in networkAllowlist && apiConfig && isNetworkGroup(group)) {
                        violations += "Allowlisted module $path must not expose network library $group:$name via `${cfg.name}`"
                    }
                    if (isHazeGroup(group)) {
                        if (path != ":core:designsystem") {
                            violations += "Haze encapsulation violation (${cfg.name}): $path must not depend on $group:$name"
                        } else if (apiConfig) {
                            violations += "Haze encapsulation violation: :core:designsystem must not expose $group:$name via `${cfg.name}`"
                        }
                    }
                    if (isCircuitOverlay(group, name)) {
                        if (path != ":core:navigation") {
                            violations += "Overlay encapsulation violation (${cfg.name}): $path must not depend on $group:$name"
                        } else if (apiConfig) {
                            violations += "Overlay encapsulation violation: :core:navigation must not expose $group:$name via `${cfg.name}`"
                        }
                    }
                }
            }

        return violations
    }

    fun checkCompileClasspath(
        modulePath: String,
        configName: String,
        root: ResolvedComponentResult,
    ): List<String> {
        val violations = mutableListOf<String>()
        val resolved = collectAllComponents(root)
        resolved.forEach { comp ->
            when (val id = comp.id) {
                is ProjectComponentIdentifier -> {
                    val targetPath = id.projectPath
                    if (targetPath != modulePath) {
                        if (targetPath == ":core:vault-native" && modulePath != ":app") {
                            violations += "Compile-classpath violation ($configName): $modulePath must not resolve :core:vault-native"
                        }
                        if (modulePath in domainModules &&
                            (targetPath == ":core:designsystem" ||
                                targetPath == ":core:navigation" ||
                                targetPath == ":core:icon-loader" ||
                                targetPath.startsWith(":feature:"))
                        ) {
                            violations += "Domain compile-classpath violation ($configName): $modulePath resolves $targetPath"
                        }
                    }
                }
                is ModuleComponentIdentifier -> {
                    if (modulePath !in networkAllowlist && isNetworkGroup(id.group)) {
                        violations += "Layer-1 compileClasspath violation ($configName): non-allowlisted module $modulePath references ${id.group}:${id.module}"
                    }
                    if (modulePath in domainModules && id.group.startsWith("androidx.compose")) {
                        violations += "Domain isolation violation ($configName): $modulePath depends on Compose artifact ${id.group}:${id.module}"
                    }
                    if (modulePath in pureJvmModules && isForbiddenInPureJvm(id.group)) {
                        violations += "Pure-JVM violation ($configName): $modulePath depends on ${id.group}:${id.module}"
                    }
                    if (modulePath != ":core:designsystem" && isHazeGroup(id.group)) {
                        violations += "Haze encapsulation violation ($configName): $modulePath compiles against ${id.group}:${id.module}"
                    }
                    if (modulePath != ":core:navigation" && isCircuitOverlay(id.group, id.module)) {
                        violations += "Overlay encapsulation violation ($configName): $modulePath compiles against ${id.group}:${id.module}"
                    }
                }
            }
        }
        return violations
    }

    fun checkRuntimeClasspath(
        modulePath: String,
        configName: String,
        root: ResolvedComponentResult,
    ): List<String> {
        val violations = mutableListOf<String>()
        violations += findUnauthorizedNetworkPaths(
            root = root,
            modulePath = modulePath,
            configName = configName,
            mustBeZero = modulePath in zeroNetworkRuntimeModules,
        )

        val resolved = collectAllComponents(root)
        resolved.forEach { comp ->
            when (val id = comp.id) {
                is ProjectComponentIdentifier -> {
                    val targetPath = id.projectPath
                    if (targetPath != modulePath) {
                        if (targetPath == ":core:vault-native" && modulePath != ":app") {
                            violations += "Runtime-classpath violation ($configName): $modulePath must not resolve :core:vault-native"
                        }
                        if (modulePath in domainModules &&
                            (targetPath == ":core:designsystem" ||
                                targetPath == ":core:navigation" ||
                                targetPath == ":core:icon-loader" ||
                                targetPath.startsWith(":feature:"))
                        ) {
                            violations += "Domain runtime-classpath violation ($configName): $modulePath resolves $targetPath"
                        }
                    }
                }
                is ModuleComponentIdentifier -> {
                    if (modulePath in domainModules && id.group.startsWith("androidx.compose")) {
                        violations += "Domain runtime isolation violation ($configName): $modulePath pulls Compose ${id.group}:${id.module}"
                    }
                    if (modulePath in pureJvmModules && isForbiddenInPureJvm(id.group)) {
                        violations += "Pure-JVM runtime violation ($configName): $modulePath pulls ${id.group}:${id.module}"
                    }
                }
            }
        }
        return violations
    }

    private fun isTestConfig(name: String): Boolean =
        name.contains("Test", ignoreCase = true) || name.startsWith("test")

    private fun isNonTestDeclaredConfig(name: String): Boolean {
        if (isTestConfig(name)) return false
        return name in setOf("api", "implementation", "compileOnly", "runtimeOnly") ||
            name.endsWith("Api") ||
            name.endsWith("Implementation") ||
            name.endsWith("CompileOnly") ||
            name.endsWith("RuntimeOnly")
    }

    private fun isApiConfig(name: String): Boolean =
        !isTestConfig(name) && (name == "api" || name.endsWith("Api"))

    private fun isNetworkGroup(group: String): Boolean =
        networkGroupPrefixes.any { group == it || group.startsWith("$it.") }

    private fun isHazeGroup(group: String): Boolean =
        group == "dev.chrisbanes.haze" || group.startsWith("dev.chrisbanes.haze.")

    private fun isCircuitOverlay(group: String, module: String): Boolean =
        group == "com.slack.circuit" && module.startsWith("circuit-overlay")

    private fun isForbiddenInPureJvm(group: String): Boolean =
        group.startsWith("androidx.") ||
            group.startsWith("com.android.") ||
            group == "net.java.dev.jna"

    private fun collectAllComponents(root: ResolvedComponentResult): Set<ResolvedComponentResult> {
        val visited = LinkedHashSet<ResolvedComponentResult>()
        val queue = ArrayDeque<ResolvedComponentResult>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (visited.add(current)) {
                current.dependencies
                    .filterIsInstance<ResolvedDependencyResult>()
                    .forEach { queue.add(it.selected) }
            }
        }
        return visited
    }

    private fun findUnauthorizedNetworkPaths(
        root: ResolvedComponentResult,
        modulePath: String,
        configName: String,
        mustBeZero: Boolean,
    ): List<String> {
        val violations = mutableListOf<String>()
        val visited = HashSet<Pair<String, Boolean>>()

        fun dfs(node: ResolvedComponentResult, passedAllowlist: Boolean, trail: List<String>) {
            val nodeLabel = when (val id = node.id) {
                is ProjectComponentIdentifier -> id.projectPath
                is ModuleComponentIdentifier -> "${id.group}:${id.module}"
                else -> id.displayName
            }
            val nowAllowlisted = passedAllowlist || (node.id as? ProjectComponentIdentifier)?.projectPath in networkAllowlist
            val state = nodeLabel to nowAllowlisted
            if (!visited.add(state)) return

            val id = node.id
            if (id is ModuleComponentIdentifier && isNetworkGroup(id.group)) {
                if (mustBeZero) {
                    violations += "Layer-2 runtimeClasspath violation ($configName): offline module $modulePath must have ZERO network libs, found ${trail.joinToString(" -> ")} -> $nodeLabel"
                } else if (!nowAllowlisted) {
                    violations += "Layer-2 runtimeClasspath violation ($configName): $modulePath pulls network lib without passing through allowlist: ${trail.joinToString(" -> ")} -> $nodeLabel"
                }
                return
            }

            node.dependencies
                .filterIsInstance<ResolvedDependencyResult>()
                .forEach { dep ->
                    dfs(dep.selected, nowAllowlisted, trail + nodeLabel)
                }
        }

        dfs(root, modulePath in networkAllowlist, emptyList())
        return violations
    }
}
