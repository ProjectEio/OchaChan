package dev.ocha

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/** Thin JNI wrapper around libocha.so, libocha_import.so and libocha_jni.so. */
object NativeBridge {
    init {
        System.loadLibrary("ocha")
        System.loadLibrary("ocha_import")
        System.loadLibrary("ocha_jni")
    }

    interface SessionCallback {
        fun onEvent(id: Long, delivery: Int, flags: Int, events: Int, data: ByteArray?)
    }

    @JvmStatic external fun nativeCall(op: String, code: String, root: String, active: String): ByteArray?
    @JvmStatic external fun nativeStart(code: String, root: String, active: String, callback: SessionCallback): Long
    @JvmStatic external fun nativeSubmit(
        id: Long, type: Int, phase: Int, device: Int, action: Int,
        value: Int, revision: Int, code: String?, x: Float, y: Float, request: Int,
    ): Int
    @JvmStatic external fun nativeExtractEntry(
        fd: Int, offset: Long, packed: Long, unpacked: Long,
        method: Int, expectedCrc: Int, dest: String,
    ): Int

    // Mirrors TlvTag in native/tlv.hpp
    private const val TLV_TEXT: Byte = 0x01
    private const val TLV_FORMATS: Byte = 0x02
    private const val TLV_BYTES: Byte = 0x03
    private const val TLV_CONFIGS: Byte = 0x04
    private const val TLV_ERROR: Byte = 0x7f

    // Mirrors OCHA_UI_SCOPE_* in sdk/include/ocha/abi.h
    const val UI_SCOPE_GLOBAL = 1
    const val UI_SCOPE_CONTAINER = 2

    // Mirrors OchaDelivery / OchaRequest in native/bridge.hpp
    const val DELIVERY_OPENED = 0
    const val DELIVERY_UPDATE = 1
    const val DELIVERY_CLOSED = 3

    const val REQ_POST = 0

    // Mirrors FrameFlags in native/frame_buffer.hpp
    const val FLAG_ANIMATING = 1
    const val FLAG_MODAL = 2
    const val FLAG_TEXT_CHANGED = 4
    const val FLAG_FONT_CHANGED = 8
    const val FLAG_PANEL_CHANGED = 16
    const val FLAG_NOTICES = 32
    const val FLAG_STALE = 64
    const val FLAG_PANEL_VALUES = 128

    // Plugin event IDs matching sdk/include/ocha/abi.h
    object Event {
        const val START_CLOCK = 0
        const val FRAME = 2
        const val TOUCH = 3
        const val PAUSE = 4
        const val RESUME = 5
        const val STOP = 6
        const val DOWN = 7
        const val CANCEL = 8
        const val TIMER = 9
        const val BACK = 10
        const val INPUT = 11
        const val CONFIG = 13

        fun bit(id: Int): Int = 1 shl id

        fun dispatchMask(requested: Int): Int {
            var mask = requested and bit(STOP).inv()
            if (mask and bit(INPUT) != 0) mask = mask or bit(BACK)
            if (mask and (bit(FRAME) or bit(TIMER)) != 0) mask = mask or bit(PAUSE) or bit(RESUME)
            return mask
        }
    }

    // Input device IDs matching sdk/include/ocha/abi.h
    object Device {
        const val POINTER = 1
        const val KEY = 2
        const val GAMEPAD = 3
        const val SYSTEM = 4
    }

    // Input phase IDs matching sdk/include/ocha/abi.h
    object Phase {
        const val DOWN = 1
        const val UP = 2
        const val CANCEL = 3
        const val MOVE = 4
    }

    data class FormatRule(val id: String, val name: String, val file: String, val prefix: ByteArray) {
        override fun equals(other: Any?): Boolean =
            this === other || (other is FormatRule && id == other.id && name == other.name && file == other.file && prefix.contentEquals(other.prefix))
        override fun hashCode(): Int {
            var h = id.hashCode()
            h = 31 * h + name.hashCode()
            h = 31 * h + file.hashCode()
            h = 31 * h + prefix.contentHashCode()
            return h
        }
    }

    private class PacketReader(private val bytes: ByteArray) {
        private val buf = ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder())
        private var offset = 0

        fun take(count: Int): Int {
            if (count < 0 || count > bytes.size - offset) throw IllegalStateException("原生数据截断")
            val start = offset
            offset += count
            return start
        }

        fun u8(): Int = bytes[take(1)].toInt() and 0xFF
        fun i32(): Int = buf.getInt(take(4))
        fun u32(): Int = buf.getInt(take(4))
        fun u64(): Long = buf.getLong(take(8))
        fun f32(): Float = buf.getFloat(take(4))

        fun rawText(): String {
            val len = u32()
            val start = take(len)
            return String(bytes, start, len, StandardCharsets.UTF_8)
        }

        fun tlv(expected: Byte): ByteArray {
            val tag = bytes[take(1)]
            val len = u32()
            val start = take(len)
            val payload = bytes.copyOfRange(start, start + len)
            if (tag == TLV_ERROR) {
                finish()
                throw IllegalStateException(String(payload, StandardCharsets.UTF_8))
            }
            if (tag != expected) throw IllegalStateException("TLV 标签不匹配（$tag）")
            return payload
        }

        fun tlvText(): String = String(tlv(TLV_TEXT), StandardCharsets.UTF_8)

        fun finish() {
            if (offset != bytes.size) throw IllegalStateException("原生数据长度不匹配")
        }
    }

    fun callText(op: String, code: String = "", game: String = "", enabled: String = ""): String {
        val raw = nativeCall(op, code, game, enabled) ?: throw IllegalStateException("引擎无法分配内存")
        val reader = PacketReader(raw)
        val text = reader.tlvText()
        reader.finish()
        return text
    }

    fun formats(code: String = "", enabled: String = ""): List<FormatRule> {
        val raw = nativeCall("formats", code, "", enabled) ?: throw IllegalStateException("引擎无法分配内存")
        val reader = PacketReader(raw)
        val payload = reader.tlv(TLV_FORMATS)
        reader.finish()
        val inner = PacketReader(payload)
        val count = inner.u32()
        val rules = ArrayList<FormatRule>(count)
        repeat(count) {
            val id = inner.tlvText()
            val name = inner.tlvText()
            val file = inner.tlvText()
            val prefix = inner.tlv(TLV_BYTES)
            rules.add(FormatRule(id, name, file, prefix))
        }
        inner.finish()
        return rules
    }

    fun configs(code: String = "", enabled: String = ""): List<PluginControl> {
        val raw = nativeCall("configs", code, "", enabled) ?: throw IllegalStateException("引擎无法分配内存")
        val reader = PacketReader(raw)
        val payload = reader.tlv(TLV_CONFIGS)
        reader.finish()
        val inner = PacketReader(payload)
        val count = inner.u32()
        val list = ArrayList<PluginControl>(count)
        repeat(count) {
            val plugin = inner.rawText()
            val id = inner.i32()
            val scope = inner.u32()
            val slot = when (inner.i32()) {
                1 -> "basic"
                2 -> "display"
                3 -> "controls"
                else -> "engine"
            }
            val kindIdx = inner.i32() - 1
            val kind = ControlKind.entries.getOrNull(kindIdx) ?: ControlKind.TOGGLE
            val label = inner.rawText()
            val value = inner.i32()
            val min = inner.i32()
            val max = inner.i32()
            val step = inner.i32().coerceAtLeast(1)
            val optCount = inner.u32()
            val opts = ArrayList<String>(optCount)
            repeat(optCount) { opts.add(inner.rawText()) }
            if (id > 0 && kind != ControlKind.BUTTON && label.isNotEmpty()) {
                list.add(PluginControl(plugin, id, kind, label, value, min, max, step, opts, slot, scope))
            }
        }
        inner.finish()
        return list
    }

    data class FrameText(
        val centered: Boolean,
        val x: Float,
        val y: Float,
        val size: Float,
        val width: Float,
        val color: Int,
        val text: String,
    )

    data class FrameFont(val file: String, val offset: Long, val length: Int)
    data class FrameNotice(val kind: String, val value: String, val engine: String? = null)

    enum class ControlKind { BUTTON, TOGGLE, SLIDER, SELECT }

    data class PluginBinding(val action: Int, val device: Int, val code: String, val label: String)

    data class PluginControl(
        val plugin: String,
        val id: Int,
        val kind: ControlKind,
        val label: String,
        val value: Int = 0,
        val min: Int = 0,
        val max: Int = 1,
        val step: Int = 1,
        val options: List<String> = emptyList(),
        val slot: String = "engine",
        val scope: Int = 0,
    ) {
        val buttonId: String get() = "button:$plugin:$id"
    }

    data class PluginAction(
        val target: String,
        val id: Int,
        val label: String,
        val buttonId: String? = null,
        val defaults: List<String> = emptyList(),
    )

    data class PluginPanel(
        val plugin: String,
        val revision: Int,
        val items: List<PluginControl>,
        val actions: Map<String, PluginAction>,
        val pointerCodes: Set<String>,
    ) {
        companion object {
            fun build(plugin: String, revision: Int, items: List<PluginControl>, bindings: List<PluginBinding>): PluginPanel {
                val defaultsMap = LinkedHashMap<String, MutableList<String>>()
                val baseActions = LinkedHashMap<String, PluginAction>()
                for (item in items) {
                    if (item.kind != ControlKind.BUTTON) continue
                    val key = "action:$plugin:${item.id}"
                    baseActions[key] = PluginAction(key, item.id, item.label, item.buttonId)
                }
                val pointers = LinkedHashSet<String>()
                for (b in bindings) {
                    val key = "action:$plugin:${b.action}"
                    if (key !in baseActions) {
                        baseActions[key] = PluginAction(key, b.action, b.label.ifEmpty { b.code })
                    }
                    defaultsMap.getOrPut(key) { mutableListOf() }.add(b.code)
                    if (b.device == 1) pointers.add(b.code)
                }
                val finalized = baseActions.mapValues { (k, v) ->
                    v.copy(defaults = defaultsMap[k] ?: emptyList())
                }
                return PluginPanel(plugin, revision, items, finalized, pointers)
            }
        }
    }

    data class NativeFrame(
        val flags: Int,
        val texts: List<FrameText>? = null,
        val font: FrameFont? = null,
        val fontChanged: Boolean = false,
        val panel: PluginPanel? = null,
        val notices: List<FrameNotice> = emptyList(),
    )

    fun decodeFrame(
        flags: Int,
        data: ByteArray?,
        previousTexts: List<FrameText>,
        previousPanel: PluginPanel?,
    ): NativeFrame {
        if (flags < 0) {
            val msg = if (data == null || data.isEmpty()) "原生会话失败" else String(data, StandardCharsets.UTF_8)
            throw IllegalStateException(msg)
        }
        if (flags == FLAG_STALE) return NativeFrame(FLAG_STALE)
        if (data == null || data.isEmpty()) return NativeFrame(flags)

        val r = PacketReader(data)
        val texts = if (flags and FLAG_TEXT_CHANGED != 0) {
            val count = r.u32()
            ArrayList<FrameText>(count).apply {
                for (i in 0 until count) {
                    val mask = r.u8()
                    val prev = if (mask == 0 || (mask and 0x7f) != 0x7f) previousTexts.getOrNull(i) else null
                    if (mask == 0 && prev != null) {
                        add(prev)
                    } else {
                        val centered = if (mask and 1 != 0) r.i32() != 0 else (prev?.centered ?: false)
                        val x = if (mask and 2 != 0) r.f32() else (prev?.x ?: 0f)
                        val y = if (mask and 4 != 0) r.f32() else (prev?.y ?: 0f)
                        val size = if (mask and 8 != 0) r.f32() else (prev?.size ?: 0f)
                        val width = if (mask and 16 != 0) r.f32() else (prev?.width ?: 0f)
                        val color = if (mask and 32 != 0) r.u32() else (prev?.color ?: -1)
                        val text = if (mask and 64 != 0) r.rawText() else (prev?.text ?: "")
                        add(FrameText(centered, x, y, size, width, color, text))
                    }
                }
            }
        } else null

        val fontChanged = flags and FLAG_FONT_CHANGED != 0
        val font = if (fontChanged) {
            val offset = r.u64()
            val len = r.u32()
            val file = r.rawText()
            if (len == 0) null else FrameFont(file, offset, len)
        } else null

        val panelFlag = flags and (FLAG_PANEL_CHANGED or FLAG_PANEL_VALUES)
        val panel = when (panelFlag) {
            FLAG_PANEL_CHANGED -> {
                val plugin = r.rawText()
                val revision = r.u32()
                val bindCount = r.u32()
                val bindings = ArrayList<PluginBinding>(bindCount)
                repeat(bindCount) {
                    bindings.add(PluginBinding(r.i32(), r.i32(), r.rawText(), r.rawText()))
                }
                val itemCount = r.u32()
                val items = ArrayList<PluginControl>(itemCount)
                repeat(itemCount) {
                    val id = r.i32()
                    val kind = ControlKind.entries[r.i32() - 1]
                    val label = r.rawText()
                    val value = r.i32()
                    val min = r.i32()
                    val max = r.i32()
                    val step = r.i32()
                    val optCount = r.u32()
                    val opts = ArrayList<String>(optCount)
                    repeat(optCount) { opts.add(r.rawText()) }
                    items.add(PluginControl(plugin, id, kind, label, value, min, max, step, opts))
                }
                PluginPanel.build(plugin, revision, items, bindings)
            }
            FLAG_PANEL_VALUES -> {
                val revision = r.u32()
                val prev = previousPanel ?: throw IllegalStateException("面板数据缺失")
                val updated = prev.items.map { item -> item.copy(value = r.i32()) }
                prev.copy(revision = revision, items = updated)
            }
            0 -> null
            else -> throw IllegalStateException("面板数据标记冲突")
        }

        val notices = if (flags and FLAG_NOTICES != 0) {
            val count = r.u32()
            ArrayList<FrameNotice>(count).apply {
                repeat(count) {
                    val kind = r.rawText()
                    val value = r.rawText()
                    val engine = if (kind == "open_player") r.rawText() else null
                    add(FrameNotice(kind, value, engine))
                }
            }
        } else emptyList()

        r.finish()
        return NativeFrame(flags, texts, font, fontChanged, panel, notices)
    }
}
