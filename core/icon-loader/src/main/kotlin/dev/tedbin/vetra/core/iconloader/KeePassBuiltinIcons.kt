package dev.tedbin.vetra.core.iconloader

/**
 * Standard KeePass 2.x / KDBX 4.1 built-in icon catalog (IDs 0..68).
 * Provides deterministic semantic labels and compact symbol badges for offline rendering
 * across both Compose UI and Autofill remote views.
 */
object KeePassBuiltinIcons {
    data class BuiltinIconMeta(
        val id: Int,
        val label: String,
        val glyph: String,
    )

    private val catalog: List<BuiltinIconMeta> = listOf(
        BuiltinIconMeta(0, "Key", "🔑"),
        BuiltinIconMeta(1, "Globe", "🌐"),
        BuiltinIconMeta(2, "Warning", "⚠"),
        BuiltinIconMeta(3, "Server", "🖥"),
        BuiltinIconMeta(4, "Marked Directory", "📂"),
        BuiltinIconMeta(5, "User Communication", "💬"),
        BuiltinIconMeta(6, "Parts", "⚙"),
        BuiltinIconMeta(7, "Notepad", "📝"),
        BuiltinIconMeta(8, "World Socket", "🔌"),
        BuiltinIconMeta(9, "Identity", "🪪"),
        BuiltinIconMeta(10, "Paper Ready", "📄"),
        BuiltinIconMeta(11, "Digicam", "📷"),
        BuiltinIconMeta(12, "IR Communication", "📡"),
        BuiltinIconMeta(13, "Multi Keys", "🗝"),
        BuiltinIconMeta(14, "Energy", "⚡"),
        BuiltinIconMeta(15, "Scanner", "🖨"),
        BuiltinIconMeta(16, "World Star", "⭐"),
        BuiltinIconMeta(17, "CD-ROM", "💿"),
        BuiltinIconMeta(18, "Monitor", "🖥"),
        BuiltinIconMeta(19, "Email", "✉"),
        BuiltinIconMeta(20, "Configuration", "🛠"),
        BuiltinIconMeta(21, "Clipboard Ready", "📋"),
        BuiltinIconMeta(22, "Paper New", "📃"),
        BuiltinIconMeta(23, "Screen", "📱"),
        BuiltinIconMeta(24, "Energy Careful", "🔋"),
        BuiltinIconMeta(25, "Email Box", "📥"),
        BuiltinIconMeta(26, "Disk", "💾"),
        BuiltinIconMeta(27, "Drive", "🖴"),
        BuiltinIconMeta(28, "Paper Q", "❓"),
        BuiltinIconMeta(29, "Terminal Encrypted", "💻"),
        BuiltinIconMeta(30, "Console", "⌨"),
        BuiltinIconMeta(31, "Printer", "🖨"),
        BuiltinIconMeta(32, "Program Icons", "📦"),
        BuiltinIconMeta(33, "Run", "▶"),
        BuiltinIconMeta(34, "Settings", "⚙"),
        BuiltinIconMeta(35, "World Computer", "🌐"),
        BuiltinIconMeta(36, "Archive", "🗄"),
        BuiltinIconMeta(37, "Home Banking", "🏦"),
        BuiltinIconMeta(38, "Drive Windows", "🪟"),
        BuiltinIconMeta(39, "Clock", "⏱"),
        BuiltinIconMeta(40, "Email Search", "🔎"),
        BuiltinIconMeta(41, "Paper Flag", "🚩"),
        BuiltinIconMeta(42, "Memory", "🧠"),
        BuiltinIconMeta(43, "Trash Bin", "🗑"),
        BuiltinIconMeta(44, "Note", "🗒"),
        BuiltinIconMeta(45, "Expired", "⏳"),
        BuiltinIconMeta(46, "Info", "ℹ"),
        BuiltinIconMeta(47, "Package", "📦"),
        BuiltinIconMeta(48, "Folder", "📁"),
        BuiltinIconMeta(49, "Folder Open", "📂"),
        BuiltinIconMeta(50, "Folder Package", "🗂"),
        BuiltinIconMeta(51, "Lock Open", "🔓"),
        BuiltinIconMeta(52, "Paper Locked", "🔒"),
        BuiltinIconMeta(53, "Checked", "✅"),
        BuiltinIconMeta(54, "Pen", "✏"),
        BuiltinIconMeta(55, "Thumbnail", "🖼"),
        BuiltinIconMeta(56, "Book", "📘"),
        BuiltinIconMeta(57, "List", "📑"),
        BuiltinIconMeta(58, "User Key", "👤"),
        BuiltinIconMeta(59, "Tool", "🔧"),
        BuiltinIconMeta(60, "Home", "🏠"),
        BuiltinIconMeta(61, "Star", "★"),
        BuiltinIconMeta(62, "Tux", "🐧"),
        BuiltinIconMeta(63, "Feather", "🪶"),
        BuiltinIconMeta(64, "Apple", "🍎"),
        BuiltinIconMeta(65, "Wiki", "📚"),
        BuiltinIconMeta(66, "Money", "💳"),
        BuiltinIconMeta(67, "Certificate", "📜"),
        BuiltinIconMeta(68, "BlackBerry", "📱"),
    )

    fun all(): List<BuiltinIconMeta> = catalog

    fun findById(id: Int): BuiltinIconMeta? = catalog.getOrNull(id)

    fun findByIconKey(iconKey: String?): BuiltinIconMeta? {
        val raw = iconKey?.trim() ?: return null
        if (raw.startsWith("custom:", ignoreCase = true)) return null
        val id = raw.toIntOrNull() ?: return null
        return findById(id)
    }
}
