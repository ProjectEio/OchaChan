import 'package:material_ui/material_ui.dart';

import '../runtime_input.dart';

/// Reads the same packets as the Android transport, without opening a session.
/// Keep the last chord after a quick tap, even when both edges land in one frame.
class InputMonitor extends ValueNotifier<String> {
  InputMonitor() : super('');
  final _held = <String>{};
  final _points = <int, String>{};
  String _lastChord = '';

  void accept(InputPacket packet) {
    final phase = packet['phase'];
    switch (packet['kind']) {
      case 'reset':
        _held.clear();
        _points.clear();
        _lastChord = '';
        value = '';
      case 'action':
      case 'key':
        final code = packet['code'] as String;
        final name = packet['kind'] == 'action' ? '动作 $code' : keyLabel(code);
        if (phase == 'up' || phase == 'cancel') {
          _held.remove(name);
        } else {
          _held.add(name);
          _lastChord = _held.join(' + ');
        }
        value = _held.isEmpty ? '$_lastChord  ·  已松开' : _held.join(' + ');
      case 'pointer':
        final id = packet['pointer'] as int;
        final mouse = packet['device'] == 'mouse';
        final finished = phase == 'up' || phase == 'cancel';
        final name = switch (phase) {
          'cancel' => '已取消',
          'scroll' => '滚动',
          'hover' => '移动',
          'up' => _points[id] ?? (mouse ? '点击' : '触摸'),
          _ =>
            !mouse
                ? '触摸'
                : switch (packet['buttons']) {
                    2 => '右键',
                    4 => '中键',
                    _ => '左键',
                  },
        };
        if (phase == 'down') _points[id] = name;
        if (finished) _points.remove(id);
        String percent(String field) =>
            '${((packet[field] as num) * 100).round()}%';
        final count = _points.length > 1 ? ' ×${_points.length}' : '';
        final label = [..._held, '$name$count'].join(' + ');
        value = '$label   ${percent('x')} · ${percent('y')}';
    }
  }
}

const _blue = Color(0xff1677f6);

class _Palette extends StatelessWidget {
  const _Palette(this.child, {this.maxWidth = 440});
  final Widget child;
  final double maxWidth;

  @override
  Widget build(BuildContext context) => Container(
    margin: const EdgeInsets.all(8),
    constraints: BoxConstraints(maxWidth: maxWidth),
    child: Material(
      color: const Color(0xf51c222d),
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(24),
        side: const BorderSide(color: Colors.white12),
      ),
      clipBehavior: Clip.antiAlias,
      elevation: 6,
      shadowColor: Colors.black45,
      child: Padding(padding: const EdgeInsets.all(5), child: child),
    ),
  );
}

Widget _tool(
  IconData icon,
  String tooltip,
  VoidCallback? onTap, {
  bool selected = false,
}) => IconButton(
  tooltip: tooltip,
  iconSize: 21,
  padding: EdgeInsets.zero,
  constraints: const BoxConstraints.tightFor(width: 44, height: 44),
  style: IconButton.styleFrom(
    foregroundColor: selected ? const Color(0xff8fc6ff) : Colors.white,
    disabledForegroundColor: Colors.white30,
    backgroundColor: selected ? const Color(0xff223e60) : Colors.transparent,
    tapTargetSize: MaterialTapTargetSize.shrinkWrap,
  ),
  onPressed: onTap,
  isSelected: selected,
  icon: Icon(icon),
);

Widget _flip(bool below, VoidCallback onFlip) => _tool(
  below
      ? Icons.vertical_align_top_rounded
      : Icons.vertical_align_bottom_rounded,
  below ? '工具栏置顶' : '工具栏置底',
  onFlip,
);

Widget _action(
  String text,
  VoidCallback onTap, {
  bool primary = false,
  IconData? icon,
}) => TextButton(
  style: TextButton.styleFrom(
    foregroundColor: Colors.white,
    backgroundColor: primary ? _blue : Colors.white10,
    minimumSize: const Size(0, 40),
    tapTargetSize: MaterialTapTargetSize.shrinkWrap,
    padding: const EdgeInsets.symmetric(horizontal: 11),
  ),
  onPressed: onTap,
  child: FittedBox(
    fit: BoxFit.scaleDown,
    child: Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        if (icon != null) ...[Icon(icon, size: 16), const SizedBox(width: 4)],
        Text(
          text,
          style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600),
        ),
      ],
    ),
  ),
);

class InputFeedbackBar extends StatelessWidget {
  const InputFeedbackBar({
    super.key,
    required this.monitor,
    required this.below,
    required this.onFlip,
    required this.onClose,
    required this.editing,
  });
  final InputMonitor monitor;
  final bool below, editing;
  final VoidCallback onFlip, onClose;

  @override
  Widget build(BuildContext context) => _Palette(
    Row(
      children: [
        _flip(below, onFlip),
        const SizedBox(width: 4),
        Expanded(
          child: ValueListenableBuilder<String>(
            valueListenable: monitor,
            builder: (_, text, _) => Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              mainAxisSize: MainAxisSize.min,
              children: [
                const Text(
                  '触控测试',
                  style: TextStyle(color: Color(0xff94c8ff), fontSize: 11),
                ),
                Text(
                  text.isEmpty ? '触碰画面或按键' : text,
                  style: const TextStyle(
                    color: Colors.white,
                    fontSize: 14,
                    fontWeight: FontWeight.w600,
                  ),
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                ),
              ],
            ),
          ),
        ),
        const SizedBox(width: 6),
        _action(editing ? '返回编辑' : '结束试按', onClose, primary: true),
      ],
    ),
  );
}

class LayoutTools extends StatelessWidget {
  const LayoutTools({
    super.key,
    required this.below,
    required this.snap,
    required this.separate,
    required this.add,
    required this.addPad,
    required this.onManage,
    this.onCancel,
    required this.undo,
    required this.redo,
    required this.onFlip,
    required this.onSnap,
    required this.onRotate,
    required this.onSeparate,
    required this.onTry,
    required this.onDone,
  });
  final bool below, snap, separate;
  final VoidCallback? add, addPad, undo, redo, onSeparate, onManage, onCancel;
  final VoidCallback onFlip, onSnap, onRotate, onTry, onDone;

  @override
  Widget build(BuildContext context) => LayoutBuilder(
    builder: (context, constraints) {
      final wide = constraints.maxWidth >= 636;
      final tools = Row(
        children: [
          for (final tool in [
            _tool(Icons.add_rounded, '添加按键', add),
            _tool(Icons.gamepad_outlined, '添加方向盘', addPad),
            _tool(Icons.layers_outlined, '管理按键', onManage),
            _tool(Icons.grid_4x4_rounded, '网格吸附', onSnap, selected: snap),
            _tool(Icons.undo_rounded, '撤销', undo),
            _tool(Icons.redo_rounded, '重做', redo),
            _flip(below, onFlip),
          ])
            Expanded(child: Center(heightFactor: 1, child: tool)),
        ],
      );
      final actions = Row(
        mainAxisAlignment: MainAxisAlignment.spaceBetween,
        children: [
          if (onCancel != null)
            _tool(Icons.close_rounded, '放弃修改', onCancel)
          else
            _tool(Icons.screen_rotation_rounded, '旋转屏幕', onRotate),
          Expanded(
            child: Tooltip(
              message: separate ? '使用当前方向的位置合并布局' : '单独保存横屏和竖屏的位置',
              child: TextButton(
                onPressed: onSeparate,
                style: TextButton.styleFrom(
                  padding: const EdgeInsets.symmetric(horizontal: 6),
                  foregroundColor: separate
                      ? const Color(0xff96cbff)
                      : Colors.white70,
                  disabledForegroundColor: Colors.white38,
                ),
                child: FittedBox(
                  fit: BoxFit.scaleDown,
                  child: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Icon(
                        separate ? Icons.link_off_rounded : Icons.link_rounded,
                        size: 17,
                      ),
                      const SizedBox(width: 5),
                      Text(separate ? '横竖独立' : '横竖同步'),
                    ],
                  ),
                ),
              ),
            ),
          ),
          SizedBox(
            width: 75,
            child: _action('试按', onTry, icon: Icons.touch_app_outlined),
          ),
          const SizedBox(width: 5),
          _action('完成', onDone, primary: true),
        ],
      );
      return _Palette(
        wide
            ? Row(
                children: [
                  Expanded(child: tools),
                  Container(
                    width: 1,
                    height: 22,
                    margin: const EdgeInsets.symmetric(horizontal: 7),
                    color: Colors.white12,
                  ),
                  Expanded(child: actions),
                ],
              )
            : Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  tools,
                  const Divider(
                    height: 7,
                    indent: 12,
                    endIndent: 12,
                    color: Colors.white12,
                  ),
                  actions,
                ],
              ),
        maxWidth: wide ? 662 : 394,
      );
    },
  );
}
