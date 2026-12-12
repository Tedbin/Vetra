package dev.tedbin.vetra.buildlogic

import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult

/**
 * Enforces Vetra Architecture Blueprint v2.5 module topology, encapsulation & dual-layer network allowlist:
 * 1. Network allowlist Layer 1 (all variant compileClasspaths + *Api exposure check):
 *    Only :feature:steam, :core:icon-loader, :core:dal-verifier may reference okhttp/ktor on compileClasspath,
 *    and they must NEVER expose network libraries via `*Api`.
 * 2. Network allowlist Layer 2 (all variant runtimeClasspaths ResolvedDependencyResult path check):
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
 * 5. UI file length guard:
 *    - Kotlin source files under :app, :core:designsystem, :core:navigation, and :feature:* must be <= 450 lines.
 */
class VetraArchitectureGuardPlugin : Plugin<Project> {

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

    private val compileClasspathNames = setOf(
        "compileClasspath",
        "debugCompileClasspath",
        "releaseCompileClasspath",
    )

    private val runtimeClasspathNames = setOf(
        "runtimeClasspath",
        "debugRuntimeClasspath",
        "releaseRuntimeClasspath",
    )

    override fun apply(rootProject: Project) {
        val aggregateTask = rootProject.tasks.register("verifyModuleDependencies") {
            group = "verification"
            description = "Verifies Vetra dual-layer network allowlist, module topology, encapsulation, and UI line limits."
        }

        rootProject.subprojects {
            val sub = this
            val moduleTask = sub.tasks.register("verifyModuleDependencies") {
                group = "verification"
                description = "Verifies Vetra architecture constraints for ${sub.path}."

                doLast {
                    val path = sub.path
                    val violations = mutableListOf<String>()

                    // 0. Plugin checks for pure-JVM and domain modules
                    if (path in pureJvmModules) {
                        if (sub.plugins.hasPlugin("com.android.library") || sub.plugins.hasPlugin("com.android.application")) {
                            violations += "Pure-JVM module $path must not apply Android Gradle Plugin"
                        }
                    }
                    if (path in domainModules && sub.plugins.hasPlugin("org.jetbrains.kotlin.plugin.compose")) {
                        violations += "Domain module $path must not apply Compose compiler plugin"
                    }

                    // 1. Declared project & external dependencies across ALL non-test / variant configurations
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

                    // 2. Layer 1: compileClasspath scan (JVM + debug + release)
                    sub.configurations
                        .filter { it.isCanBeResolved && it.name in compileClasspathNames }
                        .forEach { cfg ->
                            val resolved = collectAllComponents(cfg.incoming.resolutionResult.root)
                            resolved.forEach { comp ->
                                when (val id = comp.id) {
                                    is ProjectComponentIdentifier -> {
                                        val targetPath = id.projectPath
                                        if (targetPath != path) {
                                            if (targetPath == ":core:vault-native" && path != ":app") {
                                                violations += "Compile-classpath violation (${cfg.name}): $path must not resolve :core:vault-native"
                                            }
                                            if (path in domainModules &&
                                                (targetPath == ":core:designsystem" ||
                                                    targetPath == ":core:navigation" ||
                                                    targetPath == ":core:icon-loader" ||
                                                    targetPath.startsWith(":feature:"))
                                            ) {
                                                violations += "Domain compile-classpath violation (${cfg.name}): $path resolves $targetPath"
                                            }
                                        }
                                    }
                                    is ModuleComponentIdentifier -> {
                                        if (path !in networkAllowlist && isNetworkGroup(id.group)) {
                                            violations += "Layer-1 compileClasspath violation (${cfg.name}): non-allowlisted module $path references ${id.group}:${id.module}"
                                        }
                                        if (path in domainModules && id.group.startsWith("androidx.compose")) {
                                            violations += "Domain isolation violation (${cfg.name}): $path depends on Compose artifact ${id.group}:${id.module}"
                                        }
                                        if (path in pureJvmModules && isForbiddenInPureJvm(id.group)) {
                                            violations += "Pure-JVM violation (${cfg.name}): $path depends on ${id.group}:${id.module}"
                                        }
                                        if (path != ":core:designsystem" && isHazeGroup(id.group)) {
                                            violations += "Haze encapsulation violation (${cfg.name}): $path compiles against ${id.group}:${id.module}"
                                        }
                                        if (path != ":core:navigation" && isCircuitOverlay(id.group, id.module)) {
                                            violations += "Overlay encapsulation violation (${cfg.name}): $path compiles against ${id.group}:${id.module}"
                                        }
                                    }
                                }
                            }
                        }

                    // 3. Layer 2: runtimeClasspath scan (JVM + debug + release)
                    sub.configurations
                        .filter { it.isCanBeResolved && it.name in runtimeClasspathNames }
                        .forEach { cfg ->
                            val root = cfg.incoming.resolutionResult.root
                            violations += findUnauthorizedNetworkPaths(
                                root = root,
                                modulePath = path,
                                configName = cfg.name,
                                mustBeZero = path in zeroNetworkRuntimeModules,
                            )

                            val resolved = collectAllComponents(root)
                            resolved.forEach { comp ->
                                when (val id = comp.id) {
                                    is ProjectComponentIdentifier -> {
                                        if (id.projectPath != path && id.projectPath == ":core:vault-native" && path != ":app") {
                                            violations += "Runtime-classpath violation (${cfg.name}): $path must not resolve :core:vault-native"
                                        }
                                    }
                                    is ModuleComponentIdentifier -> {
                                        if (path in domainModules && id.group.startsWith("androidx.compose")) {
                                            violations += "Domain runtime isolation violation (${cfg.name}): $path pulls Compose ${id.group}:${id.module}"
                                        }
                                        if (path in pureJvmModules && isForbiddenInPureJvm(id.group)) {
                                            violations += "Pure-JVM runtime violation (${cfg.name}): $path pulls ${id.group}:${id.module}"
                                        }
                                    }
                                }
                            }
                        }

                    // 4. UI file 450-line guard (:app, :core:designsystem, :core:navigation, :feature:*)
                    if (path.startsWith(":feature:") || path in uiLineLimitModules) {
                        val mainSrc = sub.file("src/main")
                        if (mainSrc.exists()) {
                            mainSrc.walkTopDown()
                                .filter { it.isFile && it.extension == "kt" }
                                .forEach { ktFile ->
                                    val lineCount = ktFile.readLines().size
                                    if (lineCount > 450) {
                                        violations += "UI file line-count violation ($lineCount > 450): ${ktFile.relativeTo(rootProject.projectDir)}"
                                    }
                                }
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
            sub.tasks.matching { it.name == "check" }.configureEach {
                dependsOn(moduleTask)
            }
            aggregateTask.configure { dependsOn(moduleTask) }
        }
    }

    private fun isNonTestDeclaredConfig(name: String): Boolean {
        if (name.contains("Test", ignoreCase = true) || name.startsWith("test")) return false
        return name in setOf("api", "implementation", "compileOnly", "runtimeOnly") ||
            name.endsWith("Api") ||
            name.endsWith("Implementation") ||
            name.endsWith("CompileOnly") ||
            name.endsWith("RuntimeOnly")
    }

    private fun isApiConfig(name: String): Boolean =
        !name.contains("Test", ignoreCase = true) && (name == "api" || name.endsWith("Api"))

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
