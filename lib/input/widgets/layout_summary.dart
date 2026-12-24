import 'dart:math' as math;

import 'package:material_ui/material_ui.dart';

import '../../core/models.dart';
import '../../core/theme.dart';

/// A live miniature of the draft. The image has no independent tap targets.
class LayoutSummary extends StatelessWidget {
  const LayoutSummary({
    super.key,
    required this.container,
    required this.onEdit,
  });
  final OchaContainer container;
  final VoidCallback onEdit;

  @override
  Widget build(BuildContext context) {
    final all = container.profile.customKeys;
    final keys = all.where((k) => !k.hidden).toList();
    final hidden = all.length - keys.length;
    final split = all.any((k) => k.landscape != null);
    return InkWell(
      onTap: onEdit,
      borderRadius: BorderRadius.circular(16),
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 8),
        child: Row(
          children: [
            Container(
              width: 100,
              height: 52,
              decoration: BoxDecoration(
                color: alphaOf(Theme.of(context).colorScheme.primary, .085),
                borderRadius: BorderRadius.circular(13),
                border: Border.all(
                  color: alphaOf(Theme.of(context).colorScheme.primary, .12),
                ),
              ),
              padding: const EdgeInsets.all(5),
              child: keys.isEmpty
                  ? Icon(
                      Icons.add_rounded,
                      color: Theme.of(context).colorScheme.primary,
                    )
                  : CustomPaint(
                      painter: _Miniature(
                        keys,
                        container.profile.buttonScale,
                        Theme.of(context).colorScheme.primary,
                      ),
                    ),
            ),
            const SizedBox(width: 13),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  const Text('编辑控件布局', style: titleStyle),
                  const SizedBox(height: 4),
                  Text(
                    all.isEmpty
                        ? '添加按键或方向盘'
                        : [
                            '${keys.length} 个按键',
                            if (hidden > 0) '已隐藏 $hidden 个',
                            split ? '横竖独立' : '横竖同步',
                          ].join(' · '),
                    style: noteStyle,
                  ),
                ],
              ),
            ),
            const Icon(Icons.chevron_right_rounded, size: 19),
          ],
        ),
      ),
    );
  }
}

class _Miniature extends CustomPainter {
  const _Miniature(this.keys, this.scale, this.color);
  final List<OverlayKey> keys;
  final double scale;
  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final dot = Paint()..color = alphaOf(color, .18);
    for (var y = 3.0; y < size.height; y += 8) {
      for (var x = 4.0; x < size.width; x += 8) {
        canvas.drawCircle(Offset(x, y), .75, dot);
      }
    }
    for (final key in keys) {
      final p = key.position(true);
      final w = math.min(size.width, key.width * scale * size.height / 360);
      final h = math.min(
        size.height,
        key.circle ? w : key.height * scale * size.height / 360,
      );
      final bounds = Rect.fromLTWH(
        p.dx * (size.width - w),
        p.dy * (size.height - h),
        w,
        h,
      );
      final shape = RRect.fromRectAndRadius(
        bounds,
        Radius.circular(key.circle ? w / 2 : 1.8),
      );
      final fill = Paint()..color = alphaOf(color, key.pad != null ? .18 : .78);
      canvas.drawRRect(shape, fill);
      if (key.pad != null) {
        canvas.drawCircle(bounds.center, w * .20, Paint()..color = color);
        canvas.drawRRect(
          shape,
          Paint()
            ..color = color
            ..style = PaintingStyle.stroke
            ..strokeWidth = 1,
        );
      }
    }
  }

  @override
  bool shouldRepaint(_Miniature old) =>
      keys != old.keys || scale != old.scale || color != old.color;
}
