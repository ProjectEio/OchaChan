import 'dart:math' as math;

import 'package:material_ui/material_ui.dart';

import '../../core/models.dart';
import '../runtime_input.dart';

/// Eight directions, with independent releases for the two axes. A finger may
/// slide outside the circle without losing the held direction.
class DirectionPad extends StatefulWidget {
  const DirectionPad({
    super.key,
    required this.button,
    this.preview = false,
    required this.router,
    required this.opacity,
    required this.accent,
    required this.feedback,
    this.editing = false,
  });
  final OverlayKey button;
  final bool preview;
  final InputRouter router;
  final double opacity;
  final Color accent;
  final VoidCallback feedback;
  final bool editing;
  @override
  State<DirectionPad> createState() => _DirectionPadState();
}

class _DirectionPadState extends State<DirectionPad> {
  int? _owner;
  Offset _thumb = Offset.zero;

  bool _pressed(PadDirection d) =>
      widget.router.buttonPressed(widget.button.directionId(d), 0);

  @override
  void dispose() {
    for (final d in PadDirection.values) {
      widget.router.releaseButton(
        widget.button.directionId(d),
        0,
        cancel: true,
      );
    }
    super.dispose();
  }

  void _update(Offset vector, {bool cancel = false}) {
    final distance = vector.distance;
    // Half of a 45-degree sector on either side of the diagonal.
    final limit = distance * .3826834;
    final next = [
      if (distance > .21) ...[
        if (vector.dy < -limit) PadDirection.up,
        if (vector.dx > limit) PadDirection.right,
        if (vector.dy > limit) PadDirection.down,
        if (vector.dx < -limit) PadDirection.left,
      ],
    ];
    final button = widget.button;
    final router = widget.router;
    for (final direction in PadDirection.values) {
      if (!next.contains(direction)) {
        router.releaseButton(button.directionId(direction), 0, cancel: cancel);
      }
    }
    for (final d in next) {
      if (_pressed(d)) continue;
      final id = button.directionId(d);
      final keys = button.directions[d.name];
      if (keys == null) {
        router.press((id, 0), d.code(button.pad!));
      } else {
        router.pressButton(id, 0, keys, preview: widget.preview);
      }
    }
    setState(() => _thumb = vector / math.max(1, distance));
  }

  void _end(PointerEvent e) {
    if (_owner != e.pointer || !mounted) return;
    _owner = null;
    _update(Offset.zero, cancel: e is PointerCancelEvent);
  }

  @override
  Widget build(BuildContext context) => LayoutBuilder(
    builder: (ctx, box) {
      final side = box.biggest.shortestSide;
      final active = PadDirection.values.where(_pressed).toList();
      void move(PointerEvent event) {
        if (_owner == event.pointer && mounted) {
          _update(
            (event.localPosition - box.biggest.center(Offset.zero)) /
                (side / 2),
          );
        }
      }

      return Listener(
        behavior: HitTestBehavior.opaque,
        onPointerDown: widget.editing
            ? null
            : (e) {
                if (_owner != null) return;
                _owner = e.pointer;
                widget.feedback();
                move(e);
              },
        onPointerMove: widget.editing ? null : move,
        onPointerUp: _end,
        onPointerCancel: _end,
        child: Opacity(
          opacity: _owner != null ? 1 : widget.opacity,
          child: DecoratedBox(
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              color: Colors.black38,
              border: Border.all(
                color: widget.editing ? widget.accent : Colors.white54,
                width: 1.3,
              ),
            ),
            child: Stack(
              alignment: Alignment.center,
              children: [
                for (final (i, a) in const [
                  Alignment(0, -.90),
                  Alignment(.90, 0),
                  Alignment(0, .90),
                  Alignment(-.90, 0),
                ].indexed)
                  Align(
                    alignment: a,
                    child: Container(
                      width: side * .23,
                      height: side * .23,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        color: active.contains(PadDirection.values[i])
                            ? widget.accent
                            : Colors.transparent,
                      ),
                      child: Center(
                        child: widget.button.pad == 'wasd'
                            ? Text(
                                keyLabel(PadDirection.values[i].wasd),
                                style: TextStyle(
                                  color: Colors.white,
                                  fontSize: side * .11,
                                  fontWeight: FontWeight.w700,
                                ),
                              )
                            : RotatedBox(
                                quarterTurns: i,
                                child: Icon(
                                  Icons.keyboard_arrow_up_rounded,
                                  color: Colors.white,
                                  size: side * .2,
                                ),
                              ),
                      ),
                    ),
                  ),
                Transform.translate(
                  offset: _thumb * (side * .21),
                  child: Container(
                    width: side * .36,
                    height: side * .36,
                    decoration: BoxDecoration(
                      shape: BoxShape.circle,
                      color: active.isNotEmpty ? widget.accent : Colors.white24,
                      border: Border.all(color: Colors.white60),
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
      );
    },
  );
}

class AlignmentGrid extends CustomPainter {
  const AlignmentGrid();
  static const spacing = 16.0;
  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..color = Colors.white30
      ..strokeWidth = 1.7
      ..strokeCap = StrokeCap.round;
    for (double x = 0; x <= size.width; x += spacing) {
      for (double y = 0; y <= size.height; y += spacing) {
        canvas.drawCircle(Offset(x, y), 1, paint);
      }
    }
  }

  @override
  bool shouldRepaint(AlignmentGrid oldDelegate) => false;
}
