package dev.tedbin.vetra

import dev.tedbin.vetra.core.session.AppScope
import dev.tedbin.vetra.core.session.SanitizedDiagnosticLog
import dev.tedbin.vetra.core.session.UnlockedVaultGraph
import dev.tedbin.vetra.core.session.VaultSessionController
import dev.tedbin.vetra.core.session.WriteCoordinator
import dev.tedbin.vetra.core.vaultapi.VaultEngine
import dev.tedbin.vetra.core.vaultnative.NativeVaultEngine
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

@SingleIn(AppScope::class)
@DependencyGraph(AppScope::class)
interface VetraAppGraph {
    val vaultEngine: VaultEngine
    val writeCoordinator: WriteCoordinator
    val sessionController: VaultSessionController
    val diagnosticLog: SanitizedDiagnosticLog
    val unlockedVaultGraphFactory: UnlockedVaultGraph.Factory
    val mainActivityProvider: () -> MainActivity

    @Binds
    fun bindVaultEngine(impl: NativeVaultEngine): VaultEngine

    @Provides
    @SingleIn(AppScope::class)
    fun provideDiagnosticLog(): SanitizedDiagnosticLog = SanitizedDiagnosticLog()
}
