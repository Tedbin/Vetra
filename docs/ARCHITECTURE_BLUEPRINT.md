# Vetra 立项架构蓝图（v2.5 终审定稿版）

> **项目与仓库**：`Vetra`（`Tedbin/Vetra`，License: `GPL-3.0-or-later`）  
> **包名与标识**：`dev.tedbin.vetra`（`debug` 构建自动追加 `.debug` 后缀，与旧版 `no-bitwarden` 同机共存）  
> **SDK 基线**：`minSdk = 35`（Android 15） / `compileSdk = 37` / `targetSdk = 37`（Android 17）  
> **核心技术栈**：Rust UniFFI 同步流式内核（**Fork `keepass-rs` [MIT]** + `zeroize` + 零 Room + 零 `tokio`） + **Metro DI**（单进程懒加载 `AppGraph` + `AppComponentFactory` + `UnlockedVaultGraph`） + Jetpack Compose + **Navigation 3 + Molecule + `circuit-overlay`** + Material 3 Expressive & LiquidGlass

## 1. 架构核心原则（Architectural Invariants）

1. **Single-KDBX 单活跃库为唯一事实来源与零明文落盘（Zero-Room & Zero-Plaintext-On-Disk）**
   - 彻底移除 Room 业务数据库、89 个历史迁移脚本与 `SteamDatabase`；v1.0 明确采用**单活跃库模式**（支持安全切换或新建金库，并带 `vaultId` 隔离校验）。
   - 解锁时由 Rust 内核在原生堆中构建受保护内存金库（Protected Memory Vault），列表索引在 Rust 内存中亚毫秒级检索；密码、TOTP 密钥、Passkey 私钥、Steam `shared_secret`/`identity_secret`/`refresh_token` 均在 Rust 侧受 `ZeroizeOnDrop` 托管；`vetra-ffi` 入口首行即将敏感 `Vec<u8>` 移入 `Zeroizing<Vec<u8>>`，Fork `keepass-rs` 内整库 XML 明文缓冲与内层流解密缓冲同样以 `Zeroizing<Vec<u8>>` 包裹。
   - **严格零明文落盘与流式 IO 约束**：
     - 短敏感参数（主密码、≤64KB KeyFile、Steam Token）穿越 UniFFI/JNA 均采用 `ByteArray`（调用方 `try/finally` 立即 `fill(0)`），**绝不将 KeyFile 或明文附件写入闪存**。
     - 大体积密文 `.kdbx` 读写走本地密文 staging 路径流式 IO；大附件入库经 `ParcelFileDescriptor.use { it.fd }` 透传 `raw_fd: i32`，Rust 侧强制使用 `BorrowedFd::borrow_raw(fd).try_clone_to_owned()`（严禁 `from_raw_fd` 造成 double-close，且严禁持 `RwLock` 锁执行阻塞 FD I/O）；附件预览经 `Os.memfd_create` 或自定义 `VetraAttachmentProvider.openPipeHelper()` 管道流式吐出（`android:exported="false"` + `grantUriPermissions="true"` + 绑定会话代次的随机不透明 URI，锁库立即 `revokeUriPermission()` 并断管），导出直写目标 SAF `raw_fd`。
   - 磁盘仅保留用户 SAF 指向的 `.kdbx` 文件、本地 `.kdbx` 原生密文滚动快照（排除在系统备份之外）以及极少量 `Proto DataStore` 偏好配置。
2. **网络权限白名单严格受控**
   - 保留 `INTERNET` 权限以支持 Steam 在线能力、可选 Favicon 拉取与硬件密钥 Digital Asset Links（`assetlinks.json`）校验。
   - 网络库（OkHttp / Ktor）经由 `build-logic` 严格收口在三个白名单模块：**`:feature:steam`**、**`:core:icon-loader`** 与 **`:core:dal-verifier`**；**Rust 核心金库 workspace 零网络依赖**。
3. **单进程模型与 Android 15–17 原生一等公民**
   - **单进程模型**：`MainActivity`、`VetraAutofillService`、`VetraCredentialProviderService`、`CredentialHardwareHostActivity` 运行在同一应用进程内以共享内存金库与全局 `WriteCoordinator`；`Application.onCreate()` 仅初始化极轻量 `AppGraph` 骨架，其余依赖全量懒加载。
   - **Android 15 (`minSdk 35`)**：热态启用 Credential Manager Single-Tap 融合生物识别底栏、冷态默认走 `AuthenticationAction`（零元数据落盘）、Signal API、Autofill Inline Suggestions（键盘建议条）、原生录屏检测回调、强制 Edge-to-Edge、Private Space 单 Profile 隔离与全量 `.so` 16KB 页对齐。
   - **Android 17 (`targetSdk 37`)**：无竖屏锁定豁免（Nav3 `Scenes` 原生适配手机 / App Bubble 小浮窗 / 折叠屏 / 平板）、StrongBox 优先硬件封装密钥、全 Compose-First 渲染。
4. **轻量组合式 UI 与 DI 架构（`Metro + Nav3 + Molecule + circuit-overlay`）**
   - **Metro DI**：K2 原生编译器插件，依托 `minSdk 35` 的 `AppComponentFactory` 对 Activity/Service 做真构造函数注入，并通过 `UnlockedVaultGraph` 会话子图实现“解锁建图、锁库即断 UI 引用”。
   - **薄抽象防断裂护栏**：`:core:designsystem` 保持纯 M3E 降级逃生舱（Haze 可剥离），`:core:navigation` 封装 Overlay 接口（不让业务层直连 `circuit-overlay`），采用季度 Lockstep 升级策略控制前沿栈升级税。
5. **模块边界由编译期门禁强制执行**
   - 通过 `build-logic` Gradle 约定插件与 `verifyModuleDependencies` 任务在 CI 强制校验依赖拓扑与网络库白名单，杜绝跨 Feature 耦合与非 UI 逻辑单文件膨胀（非 UI 文件上限 450 行；声明式 Compose UI 文件按 `docs/UI_DESIGN_SPEC.md` 豁免，避免人为撕裂内聚界面与动效）。

## 2. 模块拓扑与 Metro 作用域划分（Module Topology）

```mermaid
graph TD
    APP[":app (Metro AppGraph / AppComponentFactory / Nav3 + OverlayHost / WorkManager)"]

    subgraph FEATURES["Feature 层（互相不可依赖）"]
        F_VAULT[":feature:vault (列表/详情/编辑/TOTP/内存管道附件预览)"]
        F_AUTOFILL[":feature:autofill (VetraAutofillService / Inline Suggestions / 轻量 Picker)"]
        F_PASSKEY[":feature:passkey (VetraCredentialProviderService / CredentialHardwareHostActivity / Signal)"]
        F_HWKEY[":feature:passkey-hardware (NFC/USB CTAP2 纯协议层)"]
        F_STEAM[":feature:steam (Guard/校时/确认/扫码/市场)"]
        F_DEDUP[":feature:dedup (智能去重引擎)"]
        F_SETTINGS[":feature:settings (安全/主题/快照/迁移导入/脱敏诊断包)"]
    end

    subgraph CORE_UI["UI 与设计系统层"]
        DS[":core:designsystem (M3E + LiquidGlass/Haze + 省电/无障碍降级 + 安全输入框)"]
        NAV[":core:navigation (Nav3 Keys / Scenes / Overlay 抽象契约)"]
        ICONS[":core:icon-loader (本地图标包 + Favicon, 网络白名单)"]
    end

    subgraph CORE_DOMAIN["领域与会话层（严禁依赖 Compose）"]
        SESSION[":core:session (WriteCoordinator[AppScope] / UnlockedVaultGraph / Keystore / KDF 独立线程池)"]
        SAF[":core:storage-saf (SHA-256 冲突检 / 自包含 WAL / WorkManager 乐观锁上传 / 权限降级)"]
        DAL[":core:dal-verifier (assetlinks.json 校验, 网络白名单)"]
        VAPI[":core:vault-api (纯 Kotlin 流式 FD/路径 VaultGateway 接口, 零 JNI)"]
        MODEL[":core:model (不可变 Domain DTO)"]
    end

    subgraph NATIVE["Rust 原生内核层 (UniFFI 同步流式)"]
        VAULT_NATIVE[":core:vault-native (VAPI 实现 + UniFFI 绑定 + consumer-rules.pro + libvetra_ffi.so)"]
        RUST_CORE["rust/vetra-ffi -> vetra-core -> vetra-kdbx(Fork keepass-rs) + vetra-crypto"]
    end

    APP --> F_VAULT & F_AUTOFILL & F_PASSKEY & F_HWKEY & F_STEAM & F_DEDUP & F_SETTINGS & VAULT_NATIVE
    F_VAULT & F_AUTOFILL & F_PASSKEY & F_STEAM & F_DEDUP & F_SETTINGS --> DS & NAV & SESSION & MODEL
    F_VAULT & F_AUTOFILL --> ICONS
    F_PASSKEY --> F_HWKEY
    F_HWKEY --> DAL
    SESSION --> VAPI & SAF & MODEL
    VAULT_NATIVE --> VAPI & RUST_CORE
```

### 强依赖规则与 Metro 三层作用域图
- **接口与实现解耦**：`:core:session` 仅依赖纯 Kotlin 的 `:core:vault-api`，只在 `:app` 装配 `:core:vault-native`；全部 `:core:session` 与 `:feature:*` 的 Molecule/Turbine JVM 单元测试完全脱离 `.so` 加载。
- **Metro 三层作用域图**：
  1. **`AppGraph`（`@SingleIn(AppScope::class)`，全懒加载）**：持有 `Proto DataStore`、`SafStorageEngine`、`BiometricCompositeKeyStore`、`VaultSessionController`、**全局唯一 `WriteCoordinator`（持有分离的 `localWriteMutex` 与 `safSyncMutex` 及非取消型 `applicationScope`）**、全局 `kdfMutex`、KDF 专用单线程调度器 `Dispatchers.IO.limitedParallelism(1)` 以及 512KB 脱敏诊断环形缓冲区。
  2. **`UnlockedVaultGraph`（`@SingleIn(VaultSessionScope::class)`）**：仅在解锁成功时创建，暴露只读查询网关与写穿代理；锁库瞬间立即置空 UI 引用，后台协程待 `localWriteMutex` 排空后即执行 `VaultHandle.lock()` 清零原生堆。
  3. **`AutofillPickerGraph` / `PasskeyPickerGraph`**：系统服务与 `CredentialHardwareHostActivity` 专用轻量图，不加载 Haze 管线、Steam 模块或全量图标缓存。
- **`build-logic` 双层依赖门禁**：
  - **网络白名单双层校验**：(1) 扫描非白名单模块的 **`compileClasspath`**（且禁止 3 个白名单模块以 `api` 暴露网络库），确保非白名单模块编译期不可直接引用 `okhttp`/`ktor`；(2) 扫描 `runtimeClasspath` 时通过 `ResolvedDependencyResult` 依赖路径校验，要求 `okhttp`/`ktor` **仅允许经由 3 个白名单模块传递进入**，且在纯领域/无网模块（`:core:session`、`:core:storage-saf`、`:core:vault-api`、`:core:vault-native`、`:core:model`、`:core:designsystem`、`:core:navigation`、`:feature:dedup`、`:feature:settings`）的 `runtimeClasspath` 中必须为零。
  - **层级隔离校验**：禁止领域层引入 Compose、禁止 `:feature:*` 互依（`:feature:passkey -> :feature:passkey-hardware` 为唯一显式例外）。

## 3. Cargo + Gradle 仓库骨架与平台工程规范

### 3.1 推荐目录树

```text
vetra/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── rust-toolchain.toml                 # 锁定 Rust 工具链精确版本（可复现构建）
├── THIRD_PARTY_NOTICES.md              # GPL-3.0 衍生署名与第三方许可声明
├── gradle/
│   └── libs.versions.toml
├── build-logic/
│   └── convention/                     # Android/Compose/Metro/Rust-NDK/双层依赖拓扑校验插件
├── rust/                               # 独立 Cargo Workspace（零网络、零 tokio、deny unwrap/expect）
│   ├── Cargo.toml
│   ├── Cargo.lock                      # CI 强制 --locked 构建
│   ├── deny.toml                       # cargo-deny 许可证与 CVE 门禁配置
│   ├── vendor/
│   │   └── keepass-rs/                 # Fork 的 keepass-rs（保留原 MIT LICENSE + UPSTREAM.md 补丁追踪）
│   └── crates/
│       ├── vetra-crypto/               # Argon2id / AES-GCM / ChaCha20 / TOTP / Passkey & Steam 签名
│       ├── vetra-kdbx/                 # 封装 Fork keepass-rs、FD/路径流式 IO、KDBX 3.1 只读、双向合并
│       ├── vetra-core/                 # RwLock 内存金库、CJK Bigram+拼音首字母检索索引、历史版本、去重
│       └── vetra-ffi/                  # Mozilla UniFFI 同步导出层 + CancelToken（libvetra_ffi.so）
├── app/                                # Application、VetraAppComponentFactory、MainActivity、VetraAttachmentProvider
├── core/
│   ├── model/                          # dev.tedbin.vetra.core.model（纯 Kotlin 不可变领域模型）
│   ├── vault-api/                      # 纯 Kotlin 流式 VaultEngine / VaultHandle 接口（无 Android/JNI）
│   ├── vault-native/                   # UniFFI 绑定 + consumer-rules.pro (R8 Full Mode) + cargo-ndk 16KB 对齐
│   ├── storage-saf/                    # SHA-256 冲突检、单槽 CAS WAL、WorkManager 乐观锁上传、权限降级
│   ├── dal-verifier/                   # Digital Asset Links (assetlinks.json) 受控网络校验
│   ├── session/                        # WriteCoordinator、UnlockedVaultGraph、StrongBox Keystore、KDF 调度隔离
│   ├── navigation/                     # Nav3 NavKey、ListDetailScene 策略、OverlayHost 薄抽象
│   ├── designsystem/                   # M3E、LiquidGlass/Haze（省电/无障碍降级）、VetraSecurePasswordField
│   └── icon-loader/                    # 本地已安装图标包解析 + 可选 Favicon 缓存
└── feature/
    ├── vault/                          # 密码/卡片/证件/笔记列表、详情、编辑器、TOTP、memfd/管道附件预览
    ├── autofill/                       # VetraAutofillService（Inline Suggestions + 禁自触发）、纯 URI 匹配
    ├── passkey/                        # VetraCredentialProviderService、CredentialHardwareHostActivity、Signal API
    ├── passkey-hardware/               # 纯 NFC / USB CTAP2 协议与传输层（14 个干净文件）
    ├── steam/                          # Steam Guard、SteamTimeAligner 校时、扫码/确认、库存与市场
    ├── dedup/                          # 智能去重分析与 Rust 合并执行器
    └── settings/                       # 解锁安全、单库切换/新建、主题/无障碍、快照恢复、迁移、脱敏诊断包
```

### 3.2 `settings.gradle.kts` 骨架

```kotlin
pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Vetra"

include(":app")
include(":core:model")
include(":core:vault-api")
include(":core:vault-native")
include(":core:storage-saf")
include(":core:dal-verifier")
include(":core:session")
include(":core:navigation")
include(":core:designsystem")
include(":core:icon-loader")
include(":feature:vault")
include(":feature:autofill")
include(":feature:passkey")
include(":feature:passkey-hardware")
include(":feature:steam")
include(":feature:dedup")
include(":feature:settings")
```

### 3.3 `rust/Cargo.toml` 骨架（Fork `keepass-rs`、零 `tokio`、`panic = "unwind"` 与路径脱敏）

```toml
[workspace]
resolver = "2"
members = [
    "vendor/keepass-rs",
    "crates/vetra-crypto",
    "crates/vetra-kdbx",
    "crates/vetra-core",
    "crates/vetra-ffi",
]

[workspace.package]
edition = "2024"
license = "GPL-3.0-or-later" # vendor/keepass-rs 保持独立 MIT 许可，不继承此字段

[workspace.lints.clippy]
unwrap_used = "deny"
expect_used = "deny"

[workspace.dependencies]
keepass = { path = "vendor/keepass-rs" }
# 内存安全与密码学原语
zeroize = { version = "1.8", features = ["derive", "zeroize_derive"] }
secrecy = "0.10"
argon2 = "0.5"
aes = "0.8"
cbc = "0.1"
pbkdf2 = "0.12"
chacha20 = "0.9"
chacha20poly1305 = "0.10"
sha2 = "0.10"
sha1 = "0.10"
hmac = "0.12"
getrandom = "0.2"
# Passkey / WebAuthn 签名与 CBOR/COSE
p256 = { version = "0.13", features = ["ecdsa", "pkcs8"] }
ed25519-dalek = { version = "2.1", features = ["pkcs8", "zeroize"] }
coset = "0.3"
ciborium = "0.2"
# 序列化与 Unicode 检索
serde = { version = "1.0", features = ["derive"] }
serde_json = "1.0"
base64 = "0.22"
uuid = { version = "1.11", features = ["v4"] }
unicode-normalization = "0.1"
thiserror = "2.0"
# UniFFI 同步绑定（无 tokio 多线程池负担，由 Kotlin 专用调度器驱动）
uniffi = "0.29"

[profile.dev]
opt-level = 1
lto = false
debug = true

# Release 保留 unwind 与行号表，配合 AGP debugSymbolLevel = "FULL" 剥离最终 APK 内 .so
# 并在 native-debug-symbols.zip 中保留完整行号级符号化能力
[profile.release]
opt-level = "z"
lto = true
codegen-units = 1
panic = "unwind"
strip = "none"
debug = "line-tables-only"
```

### 3.4 全量 `.so` 16KB 页对齐、AGP 剥离、R8 Full Mode 与供应链门禁

```kotlin
// core/vault-native/build.gradle.kts
// cargo-ndk 传入：RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384 --remap-path-prefix=$HOME=/build --remap-path-prefix=$PWD=/workspace"
android {
    namespace = "dev.tedbin.vetra.core.vaultnative"
    compileSdk = 37
    defaultConfig {
        minSdk = 35
        consumerProguardFiles("consumer-rules.pro") // 显式保留 uniffi.vetra_core.* 与 JNA Structure/ByValue/Library/Callback
    }
}

// app/build.gradle.kts（显式过滤 64 位 ABI 避免 jna@aar 32 位 .so 混入 APK，并启用 FULL 符号归档与剥离）
android {
    defaultConfig {
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }
    packaging {
        jniLibs { useLegacyPackaging = false }
    }
    buildTypes {
        release {
            ndk { debugSymbolLevel = "FULL" }
        }
    }
}
```
- **CI 强制门禁**：
  1. 锁定 `net.java.dev.jna:jna:5.16.0+`（`@aar`），解压最终 Release APK 扫描**全部 `.so`**（含 `libjnidispatch.so`），断言仅含 64 位 ABI、`PT_LOAD` 对齐 `>= 0x4000`（16KB）且 `readelf -S` **不含 `.debug_*` 节**，并验证 `native-debug-symbols.zip` 已归档。
  2. 运行 `cargo audit`、`cargo deny check` 与 `cargo test --locked`，拦截已知 CVE 与不兼容许可证。

### 3.5 `gradle/libs.versions.toml` 关键依赖选型

| 层级 | 锁定组件 | 用途说明 |
| :--- | :--- | :--- |
| **依赖注入** | **Metro**（K2 编译器插件） | 编译期全图校验、`AppComponentFactory` 构造注入、`UnlockedVaultGraph` 子图 |
| **UI 与动效** | Compose BOM (Compose 1.12+) + Material 3 Expressive | 声明式 UI、`SharedTransitionLayout`、`BasicSecureTextField` |
| **液态玻璃** | `dev.chrisbanes.haze:haze-glass`（支持省电/无障碍降级） | Android 15+ `GraphicsLayer` 单帧采样毛玻璃/折射 |
| **导航与双栏** | `androidx.navigation3:navigation3-runtime` & `navigation3-ui` | 类型安全回退栈、`Scenes` 自适应双栏、预测性返回 |
| **状态流** | `app.cash.molecule:molecule-runtime` + `app.cash.turbine:turbine` | Compose 语法产出 `StateFlow<UiState>` + 毫秒级纯 JVM 单测 |
| **挂起弹窗** | `com.slack.circuit:circuit-overlay`（经 `:core:navigation` 封装） | 挂起式 `OverlayHost`，统一生物识别/确认/冲突决策流 |
| **后台同步** | `androidx.work:work-runtime-ktx` | Expedited UniqueWork 承接纯密文快照的乐观锁远端 SAF 上传 |
| **系统安全** | `androidx.credentials:credentials` (1.5+) + `androidx.biometric:biometric` | Android 15 Single-Tap / AuthAction Passkey 与 `CryptoObject` 逐次解包 |
| **轻量配置** | `androidx.datastore:datastore` (Proto) | 仅存主题/自动锁超时/当前 `vaultId` 与 SAF URI/SHA-256 基线/`keyfileUri` |
| **FFI 运行时** | `net.java.dev.jna:jna:5.16.0+` (`@aar`) + UniFFI | 16KB 对齐加载 `libvetra_ffi.so`，KDF 隔离至专用单线程执行器 |

### 3.6 `Metro + Nav3 + Molecule + circuit-overlay` 平台边界规范

1. **Process Death 与安全路由拦截**：进程回收后 `UnlockedVaultGraph` 不存在。冷恢复时若 Nav3 `SavedState` 还原出 `EntryDetailKey(uuid)`，根宿主自动拦截并重定向至 `UnlockKey(pendingTarget = safeKey)`；**严禁**将密码输入草稿或编辑明文写入 `SavedStateHandle` 或 `Bundle`。
2. **`circuit-overlay` 跨配置变更与预测性返回**：挂起 Overlay 协程绑定在跨配置变更的 `ViewModel`/Retained 宿主中；`ContentWithOverlays` 存在活跃 Overlay 时优先消费预测性返回手势，防止底层页面穿透返回。
3. **前台写穿与零 FGS 确定性锁库（免疫 Android 15–17 后台启动限制与 App Freezer）**：
   - 业务修改一律采用**前台写穿（Write-Through）**：在用户点击保存/确认的前台瞬间经 `localWriteMutex` 完成本地密文快照 + WAL 落盘（几十至数百毫秒），**彻底取消后台/锁库时启动 `FOREGROUND_SERVICE_TYPE_SHORT_SERVICE`**，从根源避免 `ForegroundServiceStartNotAllowedException`。
   - 后台超时或切后台立即锁库时，主线程先同步完成 UI 脱敏（`取消进行中 Overlay` → `重置 Nav3 回退栈为 [UnlockKey]` → `销毁业务 NavEntry 的 ViewModelStore` → `置空 UI 暴露的 UnlockedVaultGraph` → `revokeUriPermission()`），随后在后台协程等待 `localWriteMutex` 排空（设有限超时）后调用 `VaultHandle.lock()`，既不阻塞主线程也不与在途写穿竞态。
   - 极少数“刚提交保存即刻按电源键息屏”的在途本地落盘，由进程内**动态 `registerReceiver`** 注册的 `ACTION_SCREEN_OFF` 广播接收器通过 `goAsync()` 兜底等待 `localWriteMutex` 排空并随即 `VaultHandle.lock()`，强制加设 **8 秒超时护栏** 并在 `finally` 中确保调用 `pendingResult.finish()`，杜绝 10 秒广播 ANR。
4. **冷/热态 Passkey、硬件密钥宿主、Autofill Inline Suggestions 与 Binder 1MB 护栏**：
   - **Passkey 与硬件密钥宿主**：热态（已解锁）在 `onBeginGetCredentialRequest` 返回 `PublicKeyCredentialEntry` + `BiometricPromptData` 走 Android 15 Single-Tap；**冷态（已锁定）默认返回 `AuthenticationAction`**（保持零元数据落盘）。由 `:feature:passkey` 提供独立的轻量透明/模态 **`CredentialHardwareHostActivity`**（清单强制 `launchMode="standard"` + 独立 `taskAffinity=""` + `excludeFromRecents="true"`，**严禁 `singleTask`/`singleInstance` 或 `FLAG_ACTIVITY_NEW_TASK`**，确保 `setResult()` 正常回传断言）专门承接 `VetraCredentialProviderService` 的 `PendingIntent`、`NfcAdapter.enableReaderMode(..., FLAG_READER_SKIP_NDEF_CHECK)`、`UsbManager.requestPermission()`（`targetSdk 34+` 强制显式 Component Intent）与 PIN/触碰交互。
   - **Autofill**：优先解析 `FillRequest.getInlineSuggestionsRequest()` 构造键盘建议条 `InlinePresentation`（不支持时降级下拉 `RemoteViews`）；锁库态返回占位 `Dataset` + `PendingIntent` 拉起轻量解锁 Picker 后回填；性能指标拆分为**Picker 首帧渲染 `< 150ms`（热态检索 `< 150ms`）**与**冷库 Argon2id 解密耗时（带进度反馈）**。
   - **Binder 1MB 事务上限护栏**：Autofill `FillResponse` 与 Passkey `BeginGetCredentialResponse` 单次 IPC 返回条数设硬上限（Top 10–15 + “查看更多”入口），图标统一缩放至 `<= 48dp` 或矢量资源，`PendingIntent` 仅传轻量 `entry_uuid` 与请求 ID，杜绝 `TransactionTooLargeException`。
   - **Private Space 与无障碍降级**：在 Android 15+ Private Space / Work Profile 下单 Profile 独立运行，跨空间访问 SAF URI 抛 `SecurityException` 时给出明确的跨空间隔离提示；当省电模式、`isCrossWindowBlurEnabled == false`、系统高对比度或减弱动画任一条件满足时，LiquidGlass 自动降级为高对比度不透明 M3E Surface。

## 4. Rust UniFFI 流式契约（`vetra_core` v2.5）、KDBX 互操作与 SAF 乐观锁落盘

> **安全、FD 所有权与并发红线**：
> 1. **严格零明文落盘与入口即时清零**：KeyFile（≤64KB）以 `bytes` 传入并在 `finally` 中 `fill(0)`；`vetra-ffi` 所有接收敏感 `Vec<u8>` 的入口首行即移入 `Zeroizing<Vec<u8>>`；`kdbx_staging/` 严格限定**仅存密文 `.kdbx`**并在启动/锁库时清扫。
> 2. **`raw_fd: i32` 跨 FFI 三条红线**：
>    - Kotlin 侧走 `pfd.use { ... it.fd }`（不调 `detachFd()`），Rust 侧强制 `BorrowedFd::borrow_raw(fd).try_clone_to_owned()`（`F_DUPFD_CLOEXEC`），**严禁调用 `OwnedFd::from_raw_fd()`**，彻底杜绝 double-close 与 FD 泄漏。
>    - **严禁持 `RwLock<VaultState>` 锁执行阻塞 FD I/O**：附件读写先在锁外缓冲至带硬上限（50–100MB）的 `Zeroizing<Vec<u8>>`，仅在拷贝/插入瞬间短暂持锁，防止外部预览器读端卡死饿死 `VaultHandle.lock()`。
>    - 对 pipe/SAF FD 严禁调用 `seek()`/`metadata().len()`（防 `ESPIPE`），纯流式 `Read`/`Write` 至 EOF。
> 3. **KDF 调度与 `CancelToken` 真实粒度**：`CancelToken` 在 **KDF 排队前、KDF 后/XML 解压前、流式编码分阶段**生效；KDF 隔离至专用单线程执行器 `Dispatchers.IO.limitedParallelism(1)`，取消后若 `kdfMutex` 仍被占用则向 UI 反馈“正在结束上一轮密钥派生”。
> 4. **Unicode 原始字节派生**：与 KeePass 2.x / KeePassXC 一致，主密码按原始 UTF-8 字节直接派生，**不做静默 NFC/NFD 规范化**；`composite_key` 明确为 **pre-KDF Raw Composite Key**。

```webidl
namespace vetra_core {
    // 解析 KDBX 头部（不解密）以检查 KDBX 3.1/4.x 版本及 Argon2id 内存需求
    [Throws=VetraError]
    KdbxHeaderInfo inspect_kdbx_header(string ciphertext_kdbx_path);

    [Throws=VetraError]
    VaultHandle open_kdbx_from_path(
        string ciphertext_kdbx_path,
        bytes password_utf8,
        bytes? keyfile_bytes,
        CancelToken cancel_token
    );

    [Throws=VetraError]
    VaultHandle create_empty_kdbx_to_path(
        string output_ciphertext_path,
        string vault_name,
        bytes password_utf8,
        bytes? keyfile_bytes,
        KdfPreset kdf_preset,
        CancelToken cancel_token
    );

    // raw_composite_key 为 pre-KDF Raw Composite Key（由 StrongBox CryptoObject 逐次解包）
    [Throws=VetraError]
    VaultHandle open_kdbx_with_composite_key_from_path(
        string ciphertext_kdbx_path,
        bytes raw_composite_key,
        CancelToken cancel_token
    );

    [Throws=VetraError]
    boolean verify_kdbx_password_from_path(
        string ciphertext_kdbx_path,
        bytes password_utf8,
        bytes? keyfile_bytes,
        CancelToken cancel_token
    );
};

interface CancelToken {
    constructor();
    void cancel();
    boolean is_cancelled();
};

// 移动端 KDF 预设：Balanced = 32 MiB / 3 iter / 2 lanes；High = 64 MiB / 4 iter / 2 lanes
enum KdfPreset { "Argon2idBalanced", "Argon2idHigh", "Argon2dCompat" };
enum EntryKind { "Login", "TotpOnly", "Passkey", "SteamGuard", "BankCard", "IdentityDoc", "SecureNote" };
enum SecretFieldKey { "Password", "TotpUri", "CardNumber", "CardCvv", "CustomProtected" };

[Error]
enum VetraError {
    "InvalidCredentials",
    "CorruptedKdbx",
    "ReadOnlyLegacyFormat",
    "VaultLocked",
    "EntryNotFound",
    "GroupNotFound",
    "ConflictRevision",
    "AttachmentTooLarge",
    "CryptoFailure",
    "IoFailure",
    "InvalidMaFile",
    "InvalidPasskeyPayload",
    "Cancelled",
    "InternalFailure",
};

dictionary KdbxHeaderInfo {
    u32 format_major;            // 3 = KDBX 3.1（只读打开，需显式确认升级）；4 = KDBX 4.x
    u32 format_minor;
    u64 kdf_memory_bytes;
    u64 kdf_iterations;
    u32 kdf_parallelism;
};

dictionary GroupSummary {
    string uuid;
    string? parent_uuid;
    string name;
    string? icon_key;
    boolean is_recycle_bin;
    u32 entry_count;
};

dictionary EntrySummary {
    string uuid;
    string group_uuid;
    EntryKind kind;
    string title;
    string subtitle;             // 脱敏用户名 / 卡号尾号 / Steam 账号名
    sequence<string> urls;
    sequence<string> tags;
    boolean is_favorite;
    boolean has_totp;
    boolean has_passkey;
    boolean has_attachments;
    string? icon_key;
    i64 updated_at_epoch_sec;
};

dictionary CustomFieldMeta {
    string key;
    string? plain_value;         // 仅非保护字段填充；保护字段为 null，按需 reveal
    boolean is_protected;
};

dictionary AttachmentMeta {
    string name;
    u64 size_bytes;
    string sha256_hex;
};

dictionary EntryDetail {
    EntrySummary summary;
    string username;
    string notes;
    sequence<CustomFieldMeta> custom_fields;
    sequence<AttachmentMeta> attachments;
    sequence<i64> history_timestamps_epoch_sec;
    i64 created_at_epoch_sec;
};

dictionary EntryDraft {
    string group_uuid;
    EntryKind kind;
    string title;
    string username;
    bytes? password_utf8;
    bytes? totp_uri_utf8;
    sequence<string> urls;
    sequence<string> tags;
    string notes;
    boolean is_favorite;
    string? icon_key;
    record<string, string> plain_custom_fields;
    record<string, bytes> protected_custom_fields_utf8;
};

dictionary OtpCodeSnapshot {
    string entry_uuid;
    string code;                 // 6/8 位数字或 5 位 Steam Guard 码
    u32 period_sec;
    u32 remaining_sec;
};

dictionary PasskeyMatch {
    string entry_uuid;
    string rp_id;
    string credential_id_b64url;
    string user_name;
    string user_display_name;
    bytes user_handle;
};

dictionary PasskeyRegistrationResult {
    string entry_uuid;
    string credential_id_b64url;
    bytes attestation_object;
    bytes authenticator_data;
    bytes cose_public_key;
};

// v1.0 暂不宣告 WebAuthn PRF 扩展（待 KPEX_PASSKEY_* 社区冻结跨客户端 PRF 标准后再启用）
dictionary PasskeyAssertionResult {
    bytes authenticator_data;
    bytes signature;
    bytes user_handle;
};

dictionary SteamGuardMetadata {
    string entry_uuid;
    string steam_id;
    string account_name;
    string device_id;
    boolean has_identity_secret;
    boolean has_refresh_token;
};

dictionary SteamSessionTokens {
    bytes? access_token_utf8;
    bytes? refresh_token_utf8;
};

dictionary MergeReport {
    u32 added_entries;
    u32 updated_entries;
    u32 deleted_entries;
    u32 conflicted_entries_preserved_in_history;
};

interface VaultHandle {
    // --- 会话、只读态与主密钥管理 ---
    boolean is_locked();
    boolean is_read_only_legacy_kdbx3();
    void lock();
    u64 dirty_revision();
    [Throws=VetraError]
    bytes export_raw_composite_key_for_keystore();
    // 显式将 KDBX 3.1 编码为 KDBX 4.1 密文（升级前自动保留原 3.1 备份）；
    // 须待远端 SAF 写回与 SHA-256 校验通过后再调 commit_kdbx4_upgrade_in_memory() 解除只读态
    [Throws=VetraError]
    void upgrade_legacy_kdbx3_to_kdbx4_path(
        string output_ciphertext_path,
        KdfPreset kdf_preset,
        CancelToken cancel_token
    );
    [Throws=VetraError]
    void commit_kdbx4_upgrade_in_memory();
    // 换密原子事务：输出新密钥加密文件到目标路径并校验通过后，由调用方提交 commit_rekey_in_memory 清零旧密钥
    [Throws=VetraError]
    void encode_rekeyed_kdbx_to_path(
        string output_ciphertext_path,
        bytes new_password_utf8,
        bytes? new_keyfile_bytes,
        KdfPreset kdf_preset,
        CancelToken cancel_token
    );
    [Throws=VetraError]
    void commit_rekey_in_memory();
    void rollback_rekey_in_memory();

    // --- 分组与条目全量 CRUD ---
    [Throws=VetraError]
    sequence<GroupSummary> list_groups();
    [Throws=VetraError]
    string create_group(string? parent_uuid, string name, string? icon_key);
    [Throws=VetraError]
    void delete_group(string group_uuid);

    [Throws=VetraError]
    sequence<EntrySummary> list_entries(string? group_uuid, EntryKind? kind_filter, string? query);
    [Throws=VetraError]
    sequence<EntrySummary> match_autofill(string? package_name, string? web_domain);
    [Throws=VetraError]
    EntryDetail get_entry_detail(string entry_uuid);
    [Throws=VetraError]
    string create_entry(EntryDraft draft);
    [Throws=VetraError]
    void update_entry(string entry_uuid, EntryDraft draft);
    [Throws=VetraError]
    void move_entry(string entry_uuid, string target_group_uuid);
    [Throws=VetraError]
    void delete_entry(string entry_uuid, boolean permanent);
    [Throws=VetraError]
    void restore_entry(string entry_uuid);
    [Throws=VetraError]
    void empty_recycle_bin();

    // --- 零明文落盘 FD 流式附件与历史版本（锁外流式读写，单附件上限 50–100MB） ---
    [Throws=VetraError]
    void read_attachment_to_fd(string entry_uuid, string name, i32 target_raw_fd);
    [Throws=VetraError]
    void put_attachment_from_fd(string entry_uuid, string name, i32 source_raw_fd);
    [Throws=VetraError]
    void delete_attachment(string entry_uuid, string name);
    [Throws=VetraError]
    void restore_history_version(string entry_uuid, i64 timestamp_epoch_sec);

    // --- 按需读取敏感字段与 TOTP（支持 Steam 服务器时间偏移） ---
    [Throws=VetraError]
    bytes reveal_secret_utf8(string entry_uuid, SecretFieldKey field_key, string? custom_field_name);
    [Throws=VetraError]
    sequence<OtpCodeSnapshot> compute_otp_batch(
        sequence<string> entry_uuids,
        i64 now_epoch_sec,
        i64 steam_time_offset_sec
    );

    // --- Passkey（兼容 KPEX_PASSKEY_* 与 Android 15 Signal API，v1.0 暂不宣告 PRF） ---
    [Throws=VetraError]
    sequence<PasskeyMatch> find_passkeys(string rp_id, sequence<string> allow_credential_ids_b64url);
    [Throws=VetraError]
    PasskeyRegistrationResult create_passkey_entry(
        string rp_id,
        string user_name,
        string user_display_name,
        bytes user_handle,
        bytes client_data_hash,
        boolean user_verified,
        string? bind_to_entry_uuid
    );
    [Throws=VetraError]
    PasskeyAssertionResult sign_passkey_assertion(
        string entry_uuid,
        bytes client_data_hash,
        boolean user_verified
    );
    [Throws=VetraError]
    void delete_passkey(string entry_uuid);
    [Throws=VetraError]
    u32 sync_passkey_accepted_ids(string rp_id, bytes user_handle, sequence<string> accepted_credential_ids_b64url);

    // --- Steam 密码学、加密/明文 .maFile 导入与会话 Token 端口 ---
    [Throws=VetraError]
    sequence<SteamGuardMetadata> list_steam_accounts();
    // 支持三种格式：明文 SDA .maFile、SDA 加密 .maFile + manifest.json、旧版 no-bitwarden 加密导出格式
    [Throws=VetraError]
    string import_steam_mafile(
        bytes payload_utf8,
        bytes? passphrase_utf8,
        bytes? sda_manifest_json_utf8,
        string? remark
    );
    [Throws=VetraError]
    bytes export_steam_mafile(string entry_uuid);
    [Throws=VetraError]
    string compute_steam_confirmation_hash(string entry_uuid, string tag, i64 aligned_steam_time_sec);
    [Throws=VetraError]
    bytes sign_steam_login_approval(string entry_uuid, bytes challenge_payload);
    [Throws=VetraError]
    SteamSessionTokens read_steam_session_tokens(string entry_uuid);
    [Throws=VetraError]
    void update_steam_session_tokens(string entry_uuid, bytes? access_token_utf8, bytes? refresh_token_utf8);

    // --- 流式密文持久化编码、回读自检与多端双向合并 ---
    [Throws=VetraError]
    void encode_kdbx_to_path(string output_ciphertext_path, CancelToken cancel_token);
    [Throws=VetraError]
    void verify_encoded_kdbx_file(string candidate_ciphertext_path, CancelToken cancel_token);
    [Throws=VetraError]
    MergeReport merge_kdbx_from_path(string remote_ciphertext_path, CancelToken cancel_token);
};
```

### 4.1 Fork `keepass-rs` 的 KDBX 互操作与中文检索规范
- **DOM 保留式 XML 透传与全量零化**：保留未知 XML 节点与属性，无损透传 KeePassXC / KeePassDX 的 `<CustomData>`、`<AutoType>`、`<CustomIcons>`；解密/序列化阶段的整库明文 XML 缓冲与内层流解密缓冲统一使用 `Zeroizing<Vec<u8>>`。
- **KDBX 3.1 旧库兼容策略**：识别 `format_major == 3` 时以**只读模式**打开，并在顶部横幅引导用户显式确认一键升级为 KDBX 4.1（升级前自动保留原 3.1 文件备份），且仅在远端 SAF 写回与 SHA-256 校验通过后才调用 `commit_kdbx4_upgrade_in_memory()` 解除内存只读态，严禁静默升级或失败后误入可写态。
- **双格式 TOTP 与 Steam 校时**：同时读写 `otp` URI 与 `TOTP Seed`/`TOTP Settings`；`:feature:steam` 的 `SteamTimeAligner`（基于 `ITwoFactorService/QueryTime` + `SystemClock.elapsedRealtime()`）计算并缓存单调时间偏移，离线降级为本机时间。
- **写盘随机材料强制刷新与 KDBX 4.1**：每次 `encode_kdbx_to_path` 强制重生成外层 IV、KDF Salt 与 `InnerRandomStreamKey`；完整保留 KDBX 4.1 自定义图标 `Name`/`LastModificationTime` 与 Group `Tags`/`PreviousParentGroup`；Passkey `signCount` 固定 `0` 且 v1.0 暂不宣告 WebAuthn `prf` 扩展。
- **中文与多语言亚毫秒级检索**：`vetra-core` 内存倒排索引采用 **Unicode NFKC + 大小写/变音折叠 + CJK Unigram/Bigram + 静态轻量拼音首字母映射表（约 40–60KB，零重依赖）**，原生支持中文子串（如“招行”/“银行”）、拼音首字母（`zsyh`）与英文前缀检索。
- **开源许可与上游追踪**：`vendor/keepass-rs/` 保留原 `MIT LICENSE`，维护 `UPSTREAM.md` 记录基线 commit 与补丁清单，每季度核对上游安全修复。

### 4.2 双锁分离 WAL、乐观锁 CAS 上传、单库切换与 `rekey` 事务
1. **双锁分离与单槽自包含 WAL**：
   - 将写锁拆分为 **`localWriteMutex`**（快速本地编码 + 快照 + WAL 原子更新，不碰网络/云盘）与 **`safSyncMutex`**（慢速远端 SAF 上传与 `rekey_vault` 写回），彻底杜绝慢速云盘 I/O 阻塞前台保存或击穿 8s 息屏护栏。
   - 每个 `vaultId` 维护单槽合并 `WalRecord { txId, vaultId, targetSafUri, snapshotPath, expectedBaseSha256, state }`，其中 `state ∈ { PENDING_SAF_COMMIT, CONFLICT_PENDING_UNLOCK }`，绝不依赖可变全局 `currentSafUri`。
2. **前台写穿 + 乐观锁 CAS `WorkManager` 异步上传**：
   - 每次业务变更在前台持 `localWriteMutex` 串行执行：流式编码至 `filesDir/kdbx_snapshots/<vaultId>/<txId>.kdbx` 并 `verify_encoded_kdbx_file()` → 原子更新 `PENDING_SAF_COMMIT` WAL → 投递 `WorkManager`（Expedited `UniqueWork`）。
   - `WorkManager` 持 `safSyncMutex` 写入 `targetSafUri` 前，**必须重新流式计算远端 SHA-256**：
     - 若 `remoteSha256 == wal.expectedBaseSha256`：流式写回并回读校验新哈希 `H1`，随后在短暂元数据锁内执行 **CAS 提交**：仅当 `activeVaultId == wal.vaultId` 时推进 `baseSha256 = H1`；若当前槽位仍是 `tx1` 则清除 WAL，若期间前台已写入新 `tx2` 则将 `currentWal.expectedBaseSha256` 推进为 `H1` 并继续上传 `tx2`（杜绝连续写穿自冲突或漏传）。
     - 若 `remoteSha256 != wal.expectedBaseSha256`（离线期间他端修改了云盘，或上次 `"wt"` 写回中途被强杀导致远端残缺）：**立即中止覆写**，将 WAL 置为 `CONFLICT_PENDING_UNLOCK`（豁免快照回收）并发送脱敏通知。
   - **解锁 WAL 优先加载**：只要当前 `vaultId` 存在**任意活跃 WAL**（`PENDING_SAF_COMMIT` 或 `CONFLICT_PENDING_UNLOCK`），下次解锁一律以 `wal.snapshotPath` 为主库打开；处于冲突态时拉取远端密文执行 `merge_kdbx_from_path()`（冲突入 History），若捕获远端 `CorruptedKdbx` 则在冲突 Overlay 提供**“以完好的本地 WAL 快照覆盖远端”**一键恢复项。
3. **单活跃库切换、新建与标准导出契约**：
   - 切换打开新 `.kdbx` 或 `create_empty_kdbx_to_path` 新建金库前，必须校验当前 `vaultId` 是否存在活跃 WAL（优先引导完成上传或合并；若用户强制切换，先取消在途 `UniqueWork` 并隔离旧库快照目录，且旧 Worker 受 `activeVaultId == wal.vaultId` 校验约束绝不污染新库基线），同时清除旧 Keystore 生物识别槽位与旧基线。
   - **标准 KDBX 导出**：复走独立 `kdbx_staging/` 密文路径经 `ACTION_CREATE_DOCUMENT` 流式写出并立即清理 staging，不污染当前库的 WAL 或基线哈希。
4. **`rekey_vault` 跨层原子事务**：
   - 持 `safSyncMutex` 先对远端 SAF 执行 SHA-256 校验与旧密钥合并 → 调用 `encode_rekeyed_kdbx_to_path` 写至新密文快照并校验 → 立即在前台流式写回目标 SAF 并回读验证 SHA-256 → 成功则 `commit_rekey_in_memory()` 清零旧密钥（失败则 `rollback_rekey_in_memory()`） → **清除旧 Keystore 生物识别槽位引导重新绑定**、更新 `keyfileUri` 并释放旧 SAF 权限 → 默认清空旧密钥历史快照并保留 1 份新密钥基线快照。
5. **SAF 持久化权限失效与目标丢失降级**：捕获 `SecurityException` / `FileNotFoundException` 时，区分 Private Space 跨空间隔离与其他权限失效，允许用户**只读应急打开最新本地密文快照**，并提供“重新授权 SAF / 另存 WAL 恢复”闭环。

## 5. 安全威胁模型、输入法防护与 Android 平台合规清单

| 防护域 | 强制工程规范 |
| :--- | :--- |
| **硬件生物识别 Keystore** | **彻底废弃旧仓 `BiometricMdkBinding.kt`**；重写为 `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)` + 每次解锁走 `BiometricPrompt.CryptoObject` 逐次解包 pre-KDF `raw_composite_key`；优先 `setIsStrongBoxBacked(true)`，捕获 `StrongBoxUnavailableException` 降级 TEE 并在设置页明示硬件等级；捕获 `KeyPermanentlyInvalidatedException` 自动清除槽位并回退主密码；Class 2 人脸设备自动降级为主密码解锁 |
| **KDF 内存与调度护栏** | `open_kdbx` 前先调 `inspect_kdbx_header`，若外部 KDBX 的 `kdf_memory_bytes > 128 MiB` 或超过当前可用内存 40% 则弹出预警防 LMK；全局 `kdfMutex` + 专用单线程执行器 `Dispatchers.IO.limitedParallelism(1)` 隔离重算 |
| **输入法与自填充防循环** | `:core:designsystem` 封装 `VetraSecurePasswordField`（基于 `BasicSecureTextField` + `InterceptPlatformTextInput` 注入 `IME_FLAG_NO_PERSONALIZED_LEARNING` 与 `IME_FLAG_NO_EXTRACT_UI`）；解锁与编辑宿主设置 `IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS`，并在 `VetraAutofillService.onFillRequest` 入口直接忽略 `packageName == context.packageName` |
| **Passkey 与硬件密钥权限** | `user_verified` 仅当 Android 15 Single-Tap `BiometricPromptData` 或 `CryptoObject` 认证真实通过时置 `true`；v1.0 暂不宣告 `prf`；清单显式声明 `android.permission.NFC` 以及 `android.hardware.nfc` / `android.hardware.usb.host`（均设 `required="false"`）；`CredentialHardwareHostActivity` 强制 `launchMode="standard"` + `taskAffinity=""` + `excludeFromRecents="true"`；`UsbManager.requestPermission()` 强制使用显式 Component Intent |
| **附件管道、备份与防窥** | `VetraAttachmentProvider` 强制 `android:exported="false"` + `grantUriPermissions="true"` + 会话绑定随机不透明 URI，锁库立即 `revokeUriPermission()` 并断管；`android:allowBackup="false"` + `dataExtractionRules` 排除 `kdbx_snapshots/` 与 `kdbx_staging/`；剪贴板敏感标记 `EXTRA_IS_SENSITIVE = true` + 30 秒自动清空；默认 `FLAG_SECURE` + Android 15 `addScreenRecordingCallback` 自动遮罩明文；无遥测前提下维护 512KB 严格白名单脱敏诊断环形日志（支持预览后导出） |
| **网络安全与许可合规** | `network_security_config.xml` 强制 `cleartextTrafficPermitted="false"`；`:feature:steam` 禁止任何日志输出 Cookie/Token；从 `Tedbin/Monica` 迁入文件须按 GPL-3.0 第 5 条保留原版权头与显著修改声明，同步维护 `THIRD_PARTY_NOTICES.md` |

## 6. 旧仓（`Tedbin/Monica` `no-bitwarden`）复用矩阵与平滑迁移路径

> 经实地核验旧仓源码（根路径 `Monica for Android/app/src/main/java/takagi/ru/monica/`），以下精准区分直迁、拆分与重写范围：

| 目标新模块 | 旧仓源文件与核验状态 | 精准迁移策略 |
| :--- | :--- | :--- |
| **`:core:session`** | `security/BiometricHelper.kt`（70 行）、`keepass/ActiveVaultLifecycleCoordinator.kt`（168 行）、`BiometricMdkBinding.kt`（94 行，存在 5 分钟免鉴权）、`ActiveVaultAccessAuthority.kt`（1,393 行，强耦合 `kotpass`） | **直迁前两项**；`BiometricMdkBinding` **彻底重写**为 StrongBox/TEE `CryptoObject`；`ActiveVaultAccessAuthority` 仅借鉴锁代次语义后**重写** |
| **`:feature:autofill`** | `PasswordUrlRuleMatcher.kt`（51 行，含 `okhttp3.HttpUrl`）、`ActiveVaultAutofillMatcher.kt`（317 行）、`EnhancedAutofillStructureParserV2.kt`（2,139 行）、`MonicaAutofillServiceNg.kt`（1,340 行） | `PasswordUrlRuleMatcher` **剥离 OkHttp 改用 `java.net.URI`**；`EnhancedAutofillStructureParserV2` 拆为 4–5 个职责单一解析器；`VetraAutofillService` **重写外壳**，补齐 Inline Suggestions、自包名忽略与 Binder 1MB 上限 |
| **`:feature:passkey`** | `PasskeyOriginResolver.kt`（151 行）、`PasskeyRpIdNormalizer.kt`（31 行）、`TrustedBrowsers.kt`（163 行）、`MonicaCredentialProviderService.kt`（510 行，耦合 Room）、`KeePassDxPasskeyCodec.kt`（127 行） | **直迁** Origin/RpId 解析器与可信列表（改用 Proto DataStore）；`KeePassDxPasskeyCodec` 作为 Rust 字节级兼容对照；**重写** `VetraCredentialProviderService`（热态 Single-Tap、冷态 `AuthenticationAction`、Signal API）并新建轻量模态 **`CredentialHardwareHostActivity`** 承接硬件密钥交互 |
| **`:feature:passkey-hardware`** | `passkey/hardware/*.kt`（**实测 24 文件**） | **仅迁入 14 个纯 CTAP/NFC/USB 协议文件**；**彻底剔除** `HardwareKeyScreen.kt`（1,984 行）、`HardwareKeyExpressiveComponents.kt`（1,142 行）与旧版 `HardwareSecurityKeyActivity.kt`（386 行，由 `:feature:passkey` 轻量宿主取代）；将 `HardwareRequestOrigin.kt` 的 `assetlinks.json` 请求抽离至 **`:core:dal-verifier`** |
| **`:feature:steam`** | `steam/network/*.kt`（8 文件）、`steam/market/*.kt`（6 文件）、`steam/profile/SteamMiniProfileBackground.kt`（349 行） | **协议与市场逻辑复用**：移除 `SteamDatabase`/`SharedPreferences`，签名与 Token 接入 Rust `VaultHandle`，新增 `SteamTimeAligner` |
| **`:feature:dedup`** | `data/dedup/DedupPasswordIdentity.kt`、`DedupModels.kt`、`DedupPasskeyPlanner.kt` | 原文件强耦合 Room/MDBX/Bitwarden，**仅复用算法思想**，基于 `EntrySummary` 与 Rust 原语重写 |
| **`:core:designsystem`** | `ui/theme/{Theme,Color,MonetPalette,CustomColorSchemeGenerator,PaletteMotion,PowerSaveCompositionLocal}.kt`、`ui/components/GlassFab.kt` + 伴生依赖 `ui/glass/*`、`perf/PowerSavePolicy.kt` | 补齐伴生文件提炼为独立设计系统，剥离 `SettingsManager`，统一升级为 Haze 2.x + 省电/无障碍自动降级 + `VetraSecurePasswordField` |
| **`:core:icon-loader`** | `ui/icons/InstalledIconCatalog.kt`（160 行，干净）+ 其余 8 个文件 | **直迁** `InstalledIconCatalog.kt`；拆离 Compose 渲染辅助与数据解析，移除 Room 实体依赖 |

### 老用户（`Tedbin/Monica` `no-bitwarden`）平滑迁移路径
- **KDBX 主库与 Passkey**：Vetra 直接通过 SAF 打开原 `.kdbx` 与 KeyFile；M1 阶段将旧仓导出的真实 KDBX（含 `KPEX_PASSKEY_*` 私钥编码、自定义图标及中文/Emoji/组合重音主密码）纳入黄金样本集验证字节级零差异互读。
- **Steam 账号迁入**：旧仓 Steam 凭据存放在即将废弃的 `SteamDatabase`，老用户在旧版 `no-bitwarden` 导出加密 `.maFile` 后，在 Vetra 内经 `import_steam_mafile(payload, passphrase, sda_manifest, remark)` 一步写入 KDBX 并受主库加密保护（同步兼容标准明文/加密 SDA `.maFile`）。

## 7. 分阶段实施路线图、风险护栏与验收门禁（14 周 + 2 周 RC 浸泡）

| 阶段 | 周期 | 交付目标 | 验收门禁（Definition of Done） |
| :--- | :--- | :--- | :--- |
| **M0：工程底座与全栈探针** | 第 1–2 周 | 初始化 `Tedbin/Vetra`（Metro + Gradle 多模块 + `build-logic` 双层拓扑校验 + `rust-toolchain.toml` + `cargo-audit`/`cargo-deny` + Fork `keepass-rs` + `consumer-rules.pro` + UniFFI 流水线） | **第 1 周跑通全栈 Release + R8 Full Mode + 16KB 真实 FFI 探针**（在混淆 Release 包内实测调用 UniFFI 结构体/错误/`VaultHandle`，验证 Metro/Nav3/Molecule/`circuit-overlay`/Haze 无 K2/R8 冲突）；CI 验证最终 APK 仅含 64 位 `.so`、全部 16KB 对齐且无 `.debug_*` 节、`native-debug-symbols.zip`（FULL）已归档 |
| **M1：Rust 流式内核与 SAF 闭环** | 第 3–5 周 | 完成 Fork `keepass-rs`（`Zeroizing` 全缓冲/DOM 透传/KDBX 4.1/KDBX 3.1 只读提交升级）、`raw_fd` 零明文锁外流式附件/CRUD/历史/双向合并/`rekey`、中文 Bigram+拼音索引、TOTP/Passkey/三格式 `.maFile`、双锁分离单槽 CAS WAL + 乐观锁 `WorkManager` 上传 | 与 KeePassXC 2.7+、KeePassDX 4.x 及旧仓真实 KDBX/Passkey/Unicode 主密码黄金样本集 100% 互开互写无损；`cargo-fuzz` 零崩溃；50MB 大附件保存 JVM 堆增量 < 16MB 且闪存零明文残留；连续写穿 CAS、离线冲突与断写 `CorruptedKdbx` 恢复模拟 100% 闭环 |
| **M2：主金库 MVP** | 第 6–8 周 | 落地 `:core:designsystem`（M3E + LiquidGlass + 省电/无障碍降级 + `VetraSecurePasswordField`）、前台写穿 `WriteCoordinator[AppScope]` + `UnlockedVaultGraph`、`Nav3 + Molecule + circuit-overlay`、StrongBox Keystore、列表/详情/编辑/TOTP/`memfd` 与 `VetraAttachmentProvider` 预览、单库切换与导出 | 单 UI 文件 <= 450 行；`:feature:vault` Molecule/Turbine 纯 JVM 单测覆盖核心状态机；后台 0s 锁库不阻塞主线程、动态 `ACTION_SCREEN_OFF` 8s 护栏与 Process Death 零残留；中文/拼音首字母搜索 < 5ms；TalkBack 与 200% 字体缩放无裁切；折叠屏双栏无缝切换 |
| **M3：系统集成与 Steam** | 第 9–12 周 | 迁入 `:feature:autofill`（Inline Suggestions + 轻量 Picker + 禁自触发 + Binder 1MB 上限）、`:feature:passkey`（热态 Single-Tap / 冷态 `AuthenticationAction` / Signal API / `CredentialHardwareHostActivity` + 14 个纯 CTAP 文件 + `:core:dal-verifier`）、`:feature:steam`（含 `SteamTimeAligner` 与加密 `.maFile` 迁移） | 真机验证 Autofill Picker 首帧 < 150ms、键盘建议条正常、无自身填充循环、Chrome/原生 App 热冷态 Passkey 与 NFC/USB 硬件密钥认证、Steam 校时/扫码审批与交易确认 |
| **M4：去重、防窥与优化** | 第 13–14 周 | 迁入 `:feature:dedup`、快照 WAL 恢复向导、Private Space 提示、剪贴板敏感标记、录屏回调防窥、512KB 脱敏诊断包导出、Baseline Profile、`THIRD_PARTY_NOTICES.md` 核验 | 全部安全、合规与隐私清单通过真机/CI 核验；启动与滚动帧率无回归；脱敏诊断包审查无敏感泄露 |
| **RC：主力机浸泡观察** | 第 15–16 周 | 主力机全场景日常使用（含云盘多端离线冲突同步、大库改密 `rekey`、单库切换与 Steam 日常确认） | 连续 2 周零 P0/P1 故障与零数据异常；随后将 `Tedbin/Monica` `no-bitwarden` 归档为只读维护备份 |
