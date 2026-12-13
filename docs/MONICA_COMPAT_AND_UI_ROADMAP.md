# Vetra 兼容 Monica (no-bitwarden) 与 UI/UX 对齐修复里程碑及任务卡

* **审查基线**：`Tedbin/Vetra`（`main @ dff0798`）对标 `Tedbin/Monica`（`no-bitwarden @ 2f16b66`）

* **合并来源**：Rust/KDBX 数据兼容源码审查 + Android UI/UX 源码对比审查 + 《Vetra兼容Monica与UI对比审查.md》全量核查

* **生成日期**：2026-12-13

## 前置基线与事实对齐

1. **数据互通边界**：Monica 的本地 Room/SQLite（`PasswordDatabase` v89 / `SteamDatabase` v5）与 MDBX 引擎和 Vetra 的纯 Rust KDBX 内核架构隔离，**`.kdbx` 是唯一互通边界**。

2. **Steam Guard 现状**：Vetra 已实现 `feature/steam/SteamGuardScreen.kt` 并注册为二级路由 `SteamKey`（`VetraToolsAndSettingsRoutes.kt:135`），同时在 `Authenticator` 页内置 `"STEAM"` 分段筛选与顶栏图标入口，但尚未成为独立顶层底栏标签页（`VetraTopLevelTab` 固定为 4 项）。

3. **历史记录与回收站现状**：Vetra 已有条目级历史预览/回滚（`EntryDetailHistorySection`）及列表回收站筛选/恢复/清空，缺失的是破坏性操作二次确认、逐字段 Diff 对比及独立回收站留存策略管理页。

4. **`MONICA_ENC_V1` 与主密码 NFC**：`vetra-core/src/migration.rs` 暂不含 `.enc.zip`（`MONICA_ENC_V1`）导入；`unicode_normalization` 目前用于 `search.rs`，主密码派生链路需与 Monica Issue #118 对齐 Unicode NFC 行为。

## 里程碑依赖总览（共 25 张原子任务卡）

| 里程碑 | 依赖前置 | 核心范围 | 出口验收标准 | 
| ----- | ----- | ----- | ----- | 
| **M1 数据安全底座** | 无 | KDBX 3.1/4.1 阻断级修复、实机夹具、NFC 与 KDF 守卫 | Monica 实机 KDBX 3.1/4.1 经 Vetra 读写回环零损坏 | 
| **M2 字段保真与防误删** | 依赖 M1 | 字段保真（含 PR #201/PRF/`.maFile`）、KeyFile/OTP、5 处删除确认与退出拦截 | 跨端互写零静默丢字段；所有删除与弃改均有强拦截 | 
| **M3 视觉底座与高频闭环** | 依赖 M2（M3-T1 可并行） | M3E 相连卡片底座、OLED 纯黑、详情/编辑页分组重构、解锁防错、返回栈 | 毛玻璃收敛完成；详情/编辑/解锁/搜索全链路无阻断 | 
| **M4 独立视图与架构对齐** | 依赖 M2/M3 | Steam 顶层闭环、主列表堆叠/OTP/脱敏、卡包/笔记独立页、FIDO2/多库、低风险 DB | 核心顶层视图与高频列表体验齐平 Monica，DB 策略收敛 | 
| **M5 恢复工作台与深度打磨** | 依赖 M3/M4 | 历史 Diff 与独立回收站、冲突合并中心、转场/2FA 临期通知、初始化/Dock/外观页 | 恢复/冲突可观测，动效、个性化、2FA 与多语言体验完整 | 

> **双轨并行策略**：M1 必须先收敛以解锁跨端数据安全；进入 M2 后，Android 视觉底座（`M3-T1`）与 UI 防误删/返回栈（`M2-T5`、`M3-T4`、`M3-T5`）可与 M2 Rust 数据轨道并行推进。

## M1：数据安全底座与 KDBX 阻断级修复（4 卡）

### M1-T1 `[Rust][Blocker]` 兼容 KDBX 3.1 亚秒级 ISO-8601 时间戳

* **依赖**：无

* **涉及文件**：`rust/vendor/keepass-rs/src/format/xml_db/timestamp.rs`（L59–97）

* **改动要点**：扩展 KDBX 3.1 时间戳解析器，除 `%Y-%m-%dT%H:%M:%SZ` 外兼容带小数秒的 RFC 3339 格式（对齐 Monica `kotpass` 在 `nano != 0` 时的输出）。

* **验收断言**：解析含 `2026-01-01T12:00:00.123Z` 与 `2026-01-01T12:00:00Z` 的 KDBX 3.1 XML 均成功且时间精度无偏差。

### M1-T2 `[Rust][Blocker]` 修复 KDBX 3.1 附件流加密错位与 0 字节附件崩溃

* **依赖**：无

* **涉及文件**：`rust/crates/vetra-core/src/lib.rs`（L1063–1095）、`rust/vendor/keepass-rs/src/format/xml_db/mod.rs`（`to_xml_kdbx3` L108–158）、`protected.rs`（L76–125）

* **改动要点**：写入 KDBX 3.1 `<Meta><Binaries><Binary>` 时禁止施加内层流加密 `Protected="True"`（避免与 Monica `Binaries.kt` 流密码失步导致后续所有密码乱码）；0 字节附件保留规范编码而非写入空 `<Binary></Binary>`。

* **验收断言**：Vetra 写回含非空附件与 0 字节附件的 KDBX 3.1 后，Monica `kotpass` 正常打开不抛 `InvalidXml`，且附件后所有条目密码解密正确。

### M1-T3 `[Rust][Blocker]` 多附件相同载荷 SHA-256 去重与索引对齐

* **依赖**：无

* **涉及文件**：`rust/vendor/keepass-rs/src/db/types/entry.rs`（`add_attachment` L450–466）

* **改动要点**：在添加附件及 KDBX 3.1/4.x 序列化阶段按内容 SHA-256 哈希去重并复用槽位索引，与 Monica `DatabaseInnerHeader.kt` / `Binaries.kt` 的 `LinkedHashMap` 去重语义一致。

* **验收断言**：多条目挂载相同载荷附件及独立附件后经 Vetra 写回，Monica 读取时所有 `BinaryReference` 精准对应，无错绑与尾部丢失。

### M1-T4 `[Rust][Blocker]` Monica 实机 KDBX 3.1/4.1 回归夹具、NFC 主密码与 KDF 阈值核验

* **依赖**：`M1-T1`、`M1-T2`、`M1-T3`

* **涉及文件**：`rust/crates/vetra-core/tests/monica_compat.rs`、`golden_samples.rs`（L204）、`KdfAndScreenOffGuards.kt`

* **改动要点**：引入 Monica-no-bitwarden 实机导出的 KDBX 3.1/4.1 样本建立 CI 双向回环套件；核验主密码进入密钥派生前的 Unicode NFC 归一化（对齐 Issue #118）；复核 `KdfAndScreenOffGuards.kt` 的 Argon2 内存阈值，避免误拒高参数库。

* **验收断言**：实机样本回环测试全绿；NFD/NFC 中文与 Emoji 主密码跨端解锁一致；常见高内存 Argon2 配置可正常打开或给出可控提示。

## M2：业务字段保真、密码学对齐与防误删护栏（6 卡）

### M2-T1 `[Rust][High]` 修复含卡号 Login 被劫持为 `BankCard` 及 `Card Expiry` 忽略

* **依赖**：`M1-T4`

* **涉及文件**：`rust/crates/vetra-core/src/lib.rs`（`infer_entry_kind` L2403–2407）、`monica_compat.rs`（L893–908, L955–959）

* **改动要点**：收窄 `BankCard` 推断规则，禁止因普通登录条目含 `Card Number` 就写入 `MonicaItemType="BANK_CARD"`；补齐 `Card Expiry` 双向读写映射。

* **验收断言**：带 `Card Number` 的登录条目保存后仍为 Login 类型，不会从 Monica 密码列表消失；`Card Expiry` 读写无损。

### M2-T2 `[Rust][High]` 写回字段全量保真（Monica 元数据、PR #201 隐藏键、PRF、`.maFile` 与嵌套副本）

* **依赖**：`M1-T4`

* **涉及文件**：`rust/crates/vetra-core/src/lib.rs`（`apply_draft_to_entry` L2497–2516）、`monica_compat.rs`（`is_monica_managed_field` L109–122）、`vetra-crypto/src/passkey.rs`、`steam.rs`、`tests/monica_compat.rs`（`item17` L779–832）

* **改动要点**：改为保留未在表单显式删除的所有原始明文/受保护字段，确保 PR #201 隐藏系统键（`monica_wifi_data`、`monica_ssh_private_key`、`monica_login_type`/`monica_sso_provider`）、`Monica*`/`monica.*`、Passkey WebAuthn PRF 扩展、Steam 加密 `.maFile` 附件、复合嵌套副本、多行含逗号 URL 与 `{REF:...}` 引用全部无损透传，且普通登录保存时不注入冗余私有字段；用 Monica `KeePassPasswordEntryWriter.kt` 真实键名重写 `item17` 测试。

* **验收断言**：含上述扩展字段的 Monica 实机条目经 Vetra 编辑标题/密码并保存后，XML Diff 除目标字段外零丢失、零污染。

### M2-T3 `[Android][High]` 修复 `EntryEditScreen` 无条件过滤银行卡保留键

* **依赖**：`M2-T1`、`M2-T2`

* **涉及文件**：`feature/vault/.../EntryEditScreen.kt`（L116–132）

* **改动要点**：将 `reservedKeys` 中的 `"Card Holder"`、`"Expiry Month"`、`"Expiry Year"`、`"Bank Name"`、`"Brand"`、`"Billing Address"` 改为仅在 `selectedKind == BankCard` 时过滤。

* **验收断言**：编辑非银行卡条目时，同名自定义字段正常回显且保存后完整保留。

### M2-T4 `[Rust][High]` KeyFile XML v2.0 校验与全类型 OTP（Yandex/HOTP/mOTP）对齐

* **依赖**：`M1-T4`

* **涉及文件**：`rust/vendor/keepass-rs/src/key/mod.rs`（L68, L111–131）、`rust/crates/vetra-crypto/src/totp.rs`（L284–285）

* **改动要点**：实现 XML v2.0 KeyFile 的 `<Data Hash="...">` 校验并移除畸形 XML 静默回退原始字节逻辑（补充 64 字节非 Hex 兼容性提示）；将 `yaotp` 默认位数从 8 位对齐为 6 位；确保 HOTP 递增触发原子写回、高阶 SHA-256/512 写回时清理冲突旧 OTP 字段，以及 mOTP PIN 元数据无损保留。

* **验收断言**：篡改哈希或畸形 XML KeyFile 返回显式错误；`yaotp` 默认输出 6 位；HOTP/SHA-256/mOTP 写回后 Monica 读取一致。

### M2-T5 `[Android][P0]` 全部 5 处破坏性删除确认、Undo 与批量删除主密码校验

* **依赖**：无（可与 M1/M2 Rust 轨道并行）

* **涉及文件**：`EntryDetailScreen`、`VaultScreens`（清空回收站与多选批量删除）、`VaultListOverlays`（左滑删除）、`EntryDetailSections`（删除附件）

* **改动要点**：5 处删除入口全部接入确认防线——单条移入回收站提供带 Undo 的 `Snackbar`；永久删除、清空回收站、附件删除接入 `AlertDialog`；批量删除支持主密码强确认并在中途异常/中断时提示「已处理 X / Y 条」。

* **验收断言**：5 处删除路径均无法一键误毁数据；取消无副作用，移入回收站点击 Undo 可恢复，批量删除中断进度准确。

### M2-T6 `[Android][P0]` `EntryEditScreen` 接入 `BackHandler` 与脏表单弃改拦截

* **依赖**：`M2-T3`

* **涉及文件**：`feature/vault/.../EntryEditScreen.kt`

* **改动要点**：追踪表单脏状态 `hasUnsavedChanges`，拦截顶栏返回按钮与系统返回手势，存在未保存更改时弹出「放弃更改 / 继续编辑」确认框。

* **验收断言**：无改动直接返回；任意字段变更后按返回必须弹窗拦截，选择继续编辑保留输入。

## M3：视觉底座与核心高频交互闭环（5 卡）

### M3-T1 `[Android][P0]` M3E 相连分组卡片视觉底座、毛玻璃收敛与 OLED 纯黑开关

* **依赖**：无（可与 M2 并行，但为 `M3-T2`/`M3-T3`、`M4-T2`/`M4-T3` 的强前置）

* **涉及文件**：`core/designsystem/`（`VetraGlassComponents.kt`、`VetraUiPrimitives.kt`、`VetraShapes.kt`、`VetraColorPalettes.kt`、`VetraThemeEngine.kt`、`VetraVisualPolicy.kt`）

* **改动要点**：将 `VetraGlassComponents.kt` 收敛至锁屏氛围层与轻量浮层；新增统一的 **M3E 相连填充式分组卡片组件**（支持首/中/尾动态圆角衔接、统一 8dp 列表外边距、高层级弹窗表面色差与深浅色高对比度）；在主题引擎中补齐/核验 **OLED 纯黑（`#000000`）** 开关。

* **验收断言**：`designsystem` 提供可复用的分组卡片容器与纯黑主题开关，正文表单与列表在亮/暗/OLED 模式下对比度达标且无毛玻璃重绘卡顿。

### M3-T2 `[Android][P0]` 密码详情页全面重构（M3E 分组层级、吸顶、复制反馈、URL 与多形态展示）

* **依赖**：`M2-T5`、`M3-T1`

* **涉及文件**：`EntryDetailScreen`（L391–396）、`EntryDetailAndEditScreens.kt`、`MainActivity.kt`（L122–128）

* **改动要点**：

  1. 顶栏移出 `verticalScroll` 固定至 `Scaffold(topBar = ...)`；分离 `isLoading` 与真实空态消除闪烁。

  2. 采用 M3E 相连卡片重构信息层级：**主凭据与绑定 TOTP 置顶**，附加参数与自定义字段按组折叠展开；对 Wi-Fi/SSH/GPG/AI API Key/条码及复合嵌套条目提供只读无损展示区。

  3. 接入全局 `SnackbarHost` 提示复制成功与剪贴板自动清除倒计时；URL 升级为多行逐条可点击跳转浏览器 + 一键复制；密码显隐补齐 `VisibilityOff` 图标；自定义字段移除笨重 `OutlinedButton` 并为明文字段补齐一键复制。

  4. 备注与展开后的明文字段包裹 `SelectionContainer` 支持自由划选；支持字段级 **QR Code / Code 128 条码同屏切换弹窗**（含 `otpauth://` 二维码）。

* **验收断言**：详情页滚动顶栏吸顶、首屏无空态闪烁；所有明/密文与 URL 均可一键复制并触发 Snackbar；长按可划选、二维码/条码可正常扫码识别。

### M3-T3 `[Android][P0]` 编辑页 M3E 动态内容块流、拖拽排序与表单可用性升级

* **依赖**：`M2-T3`、`M2-T6`、`M3-T1`

* **涉及文件**：`feature/vault/.../EntryEditScreen.kt`、`EntryDetailAndEditScreens.kt`

* **改动要点**：顶栏固定至 `Scaffold(topBar = ...)` 并分离 `isLoading` 消除空白表单闪烁；将编辑表单重构为底部固定「添加内容」入口的 **M3E 相连内容卡片流**，支持长按拖拽排序（含相向边动态圆角）并在详情页严格沿用相同顺序；补齐 `BringIntoViewOnFocus`、`ImeAction.Next` 以及字段级 `isError` / `supportingText` 内联校验。

* **验收断言**：键盘弹出不遮挡聚焦行，校验错误精准提示在字段下方；拖拽重排卡片后保存，详情页呈现顺序与编辑页 100% 一致。

### M3-T4 `[Android][P0]` 解锁页自动生物识别、加载态与安全输入框防错（Issue #118）

* **依赖**：无（与 `M1-T4` NFC 核验联调）

* **涉及文件**：`VaultUnlockScreen`、`VetraSecureField.kt`（`VetraSecurePasswordField`）

* **改动要点**：页面 `RESUMED` 且获焦时自动拉起生物识别；密码框支持 `ImeAction.Done` 提交；`isUnlocking` 展示 `CircularProgressIndicator` 防连点；参照 Monica Issue #118 改造 `VetraSecureField.kt`，保障主密码支持 Gboard 等 CJK 中文输入、多行私钥保留换行键、Steam Base64 密钥禁用自动大写。

* **验收断言**：开启生物识别进入解锁页自动弹窗；中文主密码、多行 SSH 私钥与 Base64 密钥输入均无输入法截断或误改大小写。

### M3-T5 `[Android][P0]` 搜索栏与列表多选态 `BackHandler` 返回栈接管

* **依赖**：无

* **涉及文件**：`VetraSearchableGlassTopBar`、`VaultListScreen`

* **改动要点**：为搜索展开态与列表多选态分别注册 `BackHandler`，按系统返回键优先退出局部交互态。

* **验收断言**：搜索展开按返回收起搜索并清筛选；多选态按返回退出多选而不关闭页面。

## M4：独立主视图、高频列表体验与数据策略收敛（5 卡）

### M4-T1 `[Fullstack][P0]` Steam Guard 独立顶层标签页与完整协议闭环

* **依赖**：`M2-T2`、`M3-T5`

* **涉及文件**：`VetraAdaptiveScaffold.kt`（`VetraTopLevelTab` L338–341）、`VetraTopLevelTabScreens.kt`（L166, L224）、`feature/steam/`（`SteamGuardScreen.kt`、`SteamClient.kt`、`SteamGuardPresenter.kt`、`SteamGuardDialogs.kt`）

* **改动要点**：将 `SteamGuardScreen` 从二级工具路由提升为可直达的顶层标签页入口；核查并补齐 4 种绑定方式（`.maFile`、仅密钥、账密直登、二维码直登）、登录审批与市场交易确认、好友码与 SteamID2/3/64 复制、背景卡片、恢复码查看及加密 `.maFile` 附件写回。

* **验收断言**：顶层底栏/侧栏一键直达 Steam 页，4 种绑定与交易确认闭环可用，KDBX 写回后 Monica 可无损识别为 Steam 令牌。

### M4-T2 `[Android][P1]` 主列表高密交互、智能堆叠、直连 OTP 与隐私脱敏

* **依赖**：`M2-T5`、`M3-T1`、`M3-T5`

* **涉及文件**：`VaultScreens.kt`（L148–175）、`VaultListComponents.kt`、`EntryCardViews.kt`

* **改动要点**：采用 M3E 相连卡片渲染列表；多选行显示 `Checkbox`、禁用行内复制并在悬浮操作栏补齐「全选」；区分空库 / 无搜索匹配 / 空回收站三态（空回收站隐藏新建入口）；下拉搜索增加阻尼与提示；落地银行卡末四位与安全笔记摘要隐私脱敏；密码卡片直连绑定实时 OTP 一键复制并支持同域多账号智能堆叠。

* **验收断言**：三种空态互斥准确；多选全选可用；列表态不暴露完整卡号与笔记正文；绑有 OTP 的密码行可直接一键复制实时码。

### M4-T3 `[Android][P1]` 拆分独立卡包页与安全笔记页

* **依赖**：`M3-T1`、`M3-T2`

* **涉及文件**：`feature/vault/EntryCardViews.kt`、`EntryNoteAndDocViews.kt`、`VetraSecurityCenterScreen.kt`

* **改动要点**：升级拆分为独立的**卡包视图**（卡叠浏览、顶部卡面视觉、照片导入裁剪、到期徽章，并在安全中心联动 30 天到期预警，预留会员卡/积分卡/登机牌扩展）与**安全笔记视图**（磁贴网格、CommonMark Markdown 渲染、阅读态划词与可点击任务清单）。

* **验收断言**：卡包与安全笔记拥有独立入口与专属布局；证件/银行卡临近 30 天到期在安全中心可见预警；笔记支持 Markdown 渲染与划词复制。

### M4-T4 `[Android][P1]` 硬件 FIDO2 主动管理入口与多库无闪烁快切

* **依赖**：`M3-T4`

* **涉及文件**：`feature/passkey/PasskeyManagerScreen.kt`、`CredentialHardwareHostUi.kt`、`VaultUnlockScreen`、`SettingsScreen`

* **改动要点**：基于已有的 `feature/passkey-hardware/` 在 `PasskeyManagerScreen.kt` 提供主动式物理密钥管理入口（紧凑双栏与分组 PIN 管理、只读凭据浏览）；在解锁页与设置页补充最近打开的 `.kdbx` 列表快切，切库期间保留旧列表占位并阻断误触直至新库就绪。

* **验收断言**：可主动管理物理安全密钥而非仅被动响应系统呼出；多 KDBX 切换无需每次走系统文件选择器且无白屏闪烁。

### M4-T5 `[Rust][Low]` 低风险数据策略与元数据行为对齐（#9–#13）

* **依赖**：`M2-T2`

* **涉及文件**：`rust/crates/vetra-core/src/`（Passkey 写入、`push_unique_history_snapshot`、`ensure_recycle_bin`、标签解析）

* **改动要点**：重绑 `KPEX_PASSKEY_*` 时清理陈旧 `MonicaPasskey*`（#10）；历史快照按 `HistoryMaxItems` / `HistoryMaxSize` 自动裁剪（#11）；尊重 `RecycleBinEnabled=false` 并在变更时更新 `RecycleBinChanged`（#12）；对齐冒号 `:` 标签分隔并明确未知 XML 透传边界（#9、#13）。

* **验收断言**：历史超限按最旧优先裁剪；关闭回收站的库删除条目直接永久移除；重绑 Passkey 无旧键残留。

## M5：恢复工作台、冲突中心与深度体验打磨（5 卡）

### M5-T1 `[Android][P1]` 操作时间线（字段级 Diff）与独立回收站管理页

* **依赖**：`M4-T2`、`M4-T5`

* **涉及文件**：`EntryDetailAndEditScreens.kt`（`EntryDetailHistorySection` L426–443）、新增回收站管理页/时间线视图

* **改动要点**：将历史记录对比升级为脱敏的逐字段 **Old → New 高亮 Diff**，支持一键回滚与「旧版本另存为新条目」；新增独立回收站管理页，展示删除时间、剩余留存天数、批量还原/永久删除以及 7–90 天自动清空周期配置。

* **验收断言**：任意历史版本可直观对比增删改字段并无损恢复；回收站留存倒计时与自动清理配置准确生效。

### M5-T2 `[Fullstack][P1]` 字段级交互式冲突合并中心与跨端兼容立即刷盘模式

* **依赖**：`M1-T4`、`M3-T1`、`M4-T4`

* **涉及文件**：`VetraSyncCoordinator.kt`、`WalRecoveryScreen.kt`、`VaultWriteThroughManager.kt`

* **改动要点**：针对 SAF 旁路 WAL 与 Monica 直接写回主库并发冲突的架构差异，提供「跨端兼容立即刷盘模式」选项；在 `WalRecoveryScreen` 之上升级出字段级交互式冲突比对合并页（默认遮罩敏感值、自动忽略纯访问时间/使用次数伪冲突）。

* **验收断言**：双端并发修改同一 `.kdbx` 触发冲突时，用户可逐字段取舍合并且不会因仅查看条目产生伪冲突。

### M5-T3 `[Android][P2]` `SharedBounds` 转场、导航提速与 2FA 临期/常驻微交互

* **依赖**：`M3-T2`、`M4-T1`、`M4-T2`

* **涉及文件**：列表/详情导航容器、`VetraNavTransitions.kt`、`AuthenticatorTotpCard.kt`、`VetraOtpRing.kt`（`VetraOtpCountdownRing`、`VetraOtpLinearProgress`）

* **改动要点**：列表卡片到详情接入 `SharedBounds` 转场并将切换时长从 `260ms` 调优至 `150–170ms`；TOTP 倒计时环/进度条改为帧级平滑插值；补齐验证器 2 列磁贴视图、剩余不足 5 秒自动复制下一周期码、末 5 秒全局防重叠震动，以及通知栏常驻 / Android 16 实时通知。

* **验收断言**：转场跟手无跳帧；TOTP 倒计时连续平滑，末 5 秒点击直接复制下一周期码，常驻通知可免切应用查看。

### M5-T4 `[Android][P2]` 7 步快速初始化、可定制底栏（Dock）、设置搜索与偏好持久化

* **依赖**：`M4-T1`、`M4-T3`、`M4-T4`

* **涉及文件**：`VetraAdaptiveScaffold.kt`、`SettingsScreen`、`VetraPreferencesStore`、新增引导与权限诊断页

* **改动要点**：新增 7 步快速初始化向导（含场景布局预设预览）与可定制底栏（支持自由开关与拖拽排序密码/验证器/Steam/卡包/笔记/通行密钥，同时完整保留平板/折叠屏自适应 Navigation Rail 双栏）；设置页增加全局关键词搜索定位高亮与分组权限诊断页；将排序、分组与列表密度持久化写入 `VetraPreferencesStore`。

* **验收断言**：首次启动可按预设完成布局配置；底栏排序与列表偏好冷启动重启后 100% 保留；搜索设置项可直达高亮。

### M5-T5 `[Android][P2]` 独立 M3E 外观页、触觉分级与多语言/RTL 保护

* **依赖**：`M3-T1`、`M5-T4`

* **涉及文件**：`AppearanceSettingsSheet.kt`、`VetraThemeEngine.kt`、`VetraColorPalettes.kt`、`res/`

* **改动要点**：将 `AppearanceSettingsSheet.kt` 升级为独立 M3E 外观设置页，支持精选/Catppuccin 配色、5 种子色实时亮暗预览与界面缩放（90% / 100% / 110%）；补齐 3 档触觉反馈（关/轻/强）与系统 `Reduce Motion` 适配；扩展多语言框架并确保 RTL 布局下密码、OTP 与拉丁键盘强制保持 LTR 排布。

* **验收断言**：外观页调色与缩放实时生效并持久化；开启 `Reduce Motion` 后动效降级；RTL 环境下密码与动态码方向不反转。

## 远期边界说明（M6，独立立项不阻塞 M1–M5）

* **非 KDBX 存储与迁移**：接入 `libmdbx_ffi.so` 支持 `.mdbx`、在 `migration.rs` 支持 `MONICA_ENC_V1`（`.enc.zip`）导入（Room `password_database.db` 受 Android 沙箱隔离限制不可跨应用直读）。

* **独立同步与输入生态**：内置 WebDAV/OneDrive/局域网增量同步与 Android CXP/CXF 凭据交换；零剪贴板专属安全输入法（IME）及无障碍/HyperOS 浮窗/Shizuku 兜底适配。