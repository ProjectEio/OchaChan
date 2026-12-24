import 'dart:async';

import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/theme.dart';

/// Used by both the saved settings and the temporary session menu.
class SurfaceSelector extends StatelessWidget {
  const SurfaceSelector({
    super.key,
    required this.mode,
    required this.onSelect,
    this.dark = false,
  });
  final SurfaceMode mode;
  final ValueChanged<SurfaceMode> onSelect;
  final bool dark;

  @override
  Widget build(BuildContext context) {
    final accent = Theme.of(context).colorScheme.primary;
    return Row(
      children: [
        for (final m in SurfaceMode.values) ...[
          if (m.index > 0) const SizedBox(width: 5),
          Expanded(
            child: Semantics(
              selected: m == mode,
              button: true,
              child: Material(
                color: m == mode
                    ? (dark ? const Color(0xff166fda) : accent)
                    : dark
                    ? Colors.white10
                    : OchaPalette.inset,
                borderRadius: BorderRadius.circular(17),
                child: InkWell(
                  borderRadius: BorderRadius.circular(17),
                  onTap: () => onSelect(m),
                  child: Padding(
                    padding: EdgeInsets.symmetric(
                      horizontal: 5,
                      vertical: dark ? 11 : 12,
                    ),
                    child: FittedBox(
                      fit: BoxFit.scaleDown,
                      child: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Icon(
                            m.icon,
                            size: 17,
                            color: m == mode || dark
                                ? Colors.white
                                : OchaPalette.secondary,
                          ),
                          const SizedBox(width: 5),
                          Text(
                            m.label,
                            style: TextStyle(
                              color: m == mode || dark
                                  ? Colors.white
                                  : OchaPalette.secondary,
                              fontSize: 13,
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                ),
              ),
            ),
          ),
        ],
      ],
    );
  }
}

/// Only the visible keys participate in hit testing. Fade to a faint outline
/// rather than leaving invisible active regions over the viewport.
class IdleControls extends StatefulWidget {
  const IdleControls({super.key, required this.delay, required this.child});
  final int delay;
  final Widget child;
  @override
  State<IdleControls> createState() => _IdleControlsState();
}

class _IdleControlsState extends State<IdleControls> {
  Timer? _timer;
  final _held = <int>{};
  bool get _faint => widget.delay > 0 && _held.isEmpty && _timer == null;

  void _schedule() {
    _timer?.cancel();
    _timer = widget.delay == 0 || _held.isNotEmpty
        ? null
        : Timer(
            Duration(seconds: widget.delay),
            () => setState(() => _timer = null),
          );
  }

  @override
  void initState() {
    super.initState();
    _schedule();
  }

  @override
  void didUpdateWidget(IdleControls oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.delay != oldWidget.delay) _schedule();
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  void _release(PointerEvent e) {
    if (_held.remove(e.pointer) && _held.isEmpty) _schedule();
  }

  @override
  Widget build(BuildContext context) => Listener(
    onPointerDown: (e) {
      final faded = _faint;
      _held.add(e.pointer);
      _schedule();
      if (faded) setState(() {});
    },
    onPointerUp: _release,
    onPointerCancel: _release,
    child: AnimatedOpacity(
      opacity: _faint ? .21 : 1.0,
      duration: Duration(milliseconds: _faint ? 380 : 70),
      child: widget.child,
    ),
  );
}

class PreviewCursor extends StatelessWidget {
  const PreviewCursor({super.key, required this.cursor});
  final ValueNotifier<Offset?> cursor;
  @override
  Widget build(BuildContext context) => IgnorePointer(
    child: RepaintBoundary(child: CustomPaint(painter: _CursorPainter(cursor))),
  );
}

class _CursorPainter extends CustomPainter {
  _CursorPainter(this.cursor) : super(repaint: cursor);
  final ValueNotifier<Offset?> cursor;
  static final _arrow = Path()
    ..moveTo(0, 0)
    ..lineTo(2.8, 21)
    ..lineTo(7.6, 16)
    ..lineTo(11.6, 24)
    ..lineTo(15.6, 22)
    ..lineTo(11.5, 14)
    ..lineTo(19, 13)
    ..close();

  @override
  void paint(Canvas canvas, Size size) {
    final p = cursor.value;
    if (p == null) return;
    canvas.save();
    canvas.translate(size.width * p.dx, size.height * p.dy);
    canvas.scale(p.dx > .94 ? -1 : 1, p.dy > .91 ? -1 : 1);
    canvas.drawShadow(_arrow, Colors.black87, 3, false);
    canvas.drawPath(
      _arrow,
      Paint()
        ..color = Colors.black87
        ..strokeJoin = StrokeJoin.round
        ..strokeWidth = 3
        ..style = PaintingStyle.stroke,
    );
    canvas.drawPath(_arrow, Paint()..color = Colors.white);
    canvas.restore();
  }

  @override
  bool shouldRepaint(_CursorPainter old) => old.cursor != cursor;
}
