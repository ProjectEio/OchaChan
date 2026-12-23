import 'dart:math' as math;

import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/theme.dart';

/// Shared renderer for container startup and layout previews.
class BootSceneBackdrop extends StatelessWidget {
  const BootSceneBackdrop({
    super.key,
    required this.theme,
    required this.accent,
    required this.animation,
    this.intensity = 1.0,
    this.touchPoint,
    this.ripple,
  });

  final BootSceneTheme theme;
  final Color accent;
  final Animation<double> animation;
  final double intensity;
  final Offset? touchPoint;
  final Animation<double>? ripple;

  @override
  Widget build(BuildContext context) {
    return RepaintBoundary(
      child: CustomPaint(
        painter: _BootScenePainter(
          theme: theme,
          accent: accent,
          animation: animation,
          intensity: intensity,
          touchPoint: touchPoint,
          ripple: ripple,
        ),
        child: const SizedBox.expand(),
      ),
    );
  }
}

class _BootScenePainter extends CustomPainter {
  _BootScenePainter({
    required this.theme,
    required this.accent,
    required this.animation,
    required this.intensity,
    required this.touchPoint,
    required this.ripple,
  }) : super(repaint: Listenable.merge([animation, ripple]));

  final BootSceneTheme theme;
  final Color accent;
  final Animation<double> animation;
  final double intensity;
  final Offset? touchPoint;
  final Animation<double>? ripple;

  @override
  void paint(Canvas canvas, Size size) {
    final t = animation.value * math.pi * 2;
    final rect = Offset.zero & size;

    // Base deep gradient tuned per container scene.
    final baseTop = Color.lerp(
      const Color(0xFF06080C),
      accent,
      0.14 * intensity,
    )!;
    const baseBottom = Color(0xFF05070A);
    canvas.drawRect(
      rect,
      Paint()
        ..shader = LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [baseTop, baseBottom],
        ).createShader(rect),
    );

    switch (theme) {
      case BootSceneTheme.matchaWave:
        _paintMatchaWave(canvas, size, t);
      case BootSceneTheme.neonPulse:
        _paintNeonPulse(canvas, size, t);
      case BootSceneTheme.crtTerminal:
        _paintCrtTerminal(canvas, size, t);
      case BootSceneTheme.sakuraDrift:
        _paintSakuraDrift(canvas, size, t);
    }

    final progress = ripple?.value ?? 1.0;
    if (touchPoint != null && progress < 1) {
      final rippleRadius = 10 + 52 * Curves.easeOut.transform(progress);
      final rippleOpacity = (1 - progress) * .65;
      canvas.drawCircle(
        touchPoint!,
        rippleRadius,
        Paint()
          ..style = PaintingStyle.stroke
          ..strokeWidth = 2.0
          ..color = alphaOf(accent, rippleOpacity),
      );
      canvas.drawCircle(
        touchPoint!,
        14,
        Paint()..color = alphaOf(Colors.white, (1 - progress) * .24),
      );
    }
  }

  void _paintMatchaWave(Canvas canvas, Size size, double t) {
    final center = Offset(size.width * 0.72, size.height * 0.28);
    for (int i = 0; i < 3; i++) {
      final phase = t + i * 2.09;
      final r = size.shortestSide * (0.22 + i * 0.12) + math.sin(phase) * 8;
      canvas.drawCircle(
        center,
        r,
        Paint()
          ..style = PaintingStyle.stroke
          ..strokeWidth = 1.4
          ..color = alphaOf(accent, (0.22 - i * 0.05) * intensity),
      );
    }

    // Layered organic tea-mist waves.
    for (int layer = 0; layer < 3; layer++) {
      final path = Path();
      final baseY = size.height * (0.58 + layer * 0.11);
      path.moveTo(0, size.height);
      path.lineTo(0, baseY);
      for (double x = 0; x <= size.width; x += 12) {
        final nx = x / size.width;
        final y =
            baseY +
            math.sin(nx * math.pi * (2.2 + layer * 0.4) + t + layer * 1.4) *
                (18 - layer * 3) +
            math.cos(nx * math.pi * 1.1 - t * 0.5) * 9;
        path.lineTo(x, y);
      }
      path.lineTo(size.width, size.height);
      path.close();
      canvas.drawPath(
        path,
        Paint()..color = alphaOf(accent, (0.09 + layer * 0.04) * intensity),
      );
    }

    // Floating mist orbs.
    final orbPaint = Paint();
    for (int i = 0; i < 14; i++) {
      final seed = i * 1.73;
      final x =
          ((seed * 131) % 100) / 100 * size.width + math.sin(t + seed) * 14;
      final y =
          ((seed * 73) % 100) / 100 * size.height +
          math.cos(t + seed * 0.8) * 12;
      orbPaint.color = alphaOf(
        Colors.white,
        (0.08 + (i % 3) * 0.04) * intensity,
      );
      canvas.drawCircle(Offset(x, y), 1.8 + (i % 4), orbPaint);
    }
  }

  void _paintNeonPulse(Canvas canvas, Size size, double t) {
    final horizonY = size.height * 0.56;
    final gridPaint = Paint()
      ..strokeWidth = 1.0
      ..color = alphaOf(accent, 0.22 * intensity);

    // Perspective vertical lines.
    final vanish = Offset(size.width * 0.5, horizonY);
    for (int i = -6; i <= 6; i++) {
      final bottomX = size.width * 0.5 + i * size.width * 0.14;
      canvas.drawLine(vanish, Offset(bottomX, size.height), gridPaint);
    }

    // Moving horizontal depth lines.
    final scroll = (animation.value * 4) % 1.0;
    for (int i = 0; i < 8; i++) {
      final p = ((i + scroll) / 8);
      final eased = p * p;
      final y = horizonY + (size.height - horizonY) * eased;
      canvas.drawLine(
        Offset(0, y),
        Offset(size.width, y),
        Paint()
          ..strokeWidth = 0.8 + eased * 1.1
          ..color = alphaOf(accent, (0.06 + eased * 0.28) * intensity),
      );
    }

    // Glowing horizon sun / core pulse.
    final pulse = 1.0 + math.sin(t * 2) * 0.06;
    final sunCenter = Offset(size.width * 0.5, horizonY - 22);
    canvas.drawCircle(
      sunCenter,
      size.shortestSide * 0.22 * pulse,
      Paint()
        ..shader =
            RadialGradient(
              colors: [
                alphaOf(accent, 0.42 * intensity),
                alphaOf(const Color(0xFF818CF8), 0.16 * intensity),
                Colors.transparent,
              ],
            ).createShader(
              Rect.fromCircle(
                center: sunCenter,
                radius: size.shortestSide * 0.26,
              ),
            ),
    );
  }

  void _paintCrtTerminal(Canvas canvas, Size size, double t) {
    // Subtle scanlines.
    final scanPaint = Paint()
      ..color = alphaOf(accent, 0.06 * intensity)
      ..strokeWidth = 1;
    for (double y = 0; y < size.height; y += 6) {
      canvas.drawLine(Offset(0, y), Offset(size.width, y), scanPaint);
    }

    // Sweeping phosphor bar.
    final sweepY = ((animation.value * 1.5) % 1.0) * size.height;
    canvas.drawRect(
      Rect.fromLTWH(0, sweepY - 28, size.width, 56),
      Paint()
        ..shader = LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [
            Colors.transparent,
            alphaOf(accent, 0.14 * intensity),
            Colors.transparent,
          ],
        ).createShader(Rect.fromLTWH(0, sweepY - 28, size.width, 56)),
    );

    // Abstract telemetry bar matrix.
    final barPaint = Paint();
    for (int i = 0; i < 16; i++) {
      final y = size.height * 0.14 + i * (size.height * 0.048);
      final wFactor = 0.18 + 0.48 * (0.5 + 0.5 * math.sin(t + i * 0.9));
      barPaint.color = alphaOf(accent, (0.06 + (i % 3) * 0.04) * intensity);
      canvas.drawRRect(
        RRect.fromRectAndRadius(
          Rect.fromLTWH(size.width * 0.08, y, size.width * wFactor, 4),
          const Radius.circular(2),
        ),
        barPaint,
      );
    }
  }

  void _paintSakuraDrift(Canvas canvas, Size size, double t) {
    // Soft diagonal bokeh lights.
    for (int i = 0; i < 4; i++) {
      final center = Offset(
        size.width * (0.2 + i * 0.24) + math.sin(t + i) * 18,
        size.height * (0.22 + (i % 2) * 0.34),
      );
      final rad = size.shortestSide * (0.22 + (i % 2) * 0.08);
      canvas.drawCircle(
        center,
        rad,
        Paint()
          ..shader = RadialGradient(
            colors: [alphaOf(accent, 0.16 * intensity), Colors.transparent],
          ).createShader(Rect.fromCircle(center: center, radius: rad)),
      );
    }

    // Falling drifting sakura petals.
    final petalPaint = Paint();
    for (int i = 0; i < 18; i++) {
      final speed = 0.6 + (i % 4) * 0.18;
      final progress = (animation.value * speed + i * 0.19) % 1.0;
      final x =
          ((i * 53) % 100) / 100 * size.width + math.sin(t + i * 1.1) * 26;
      final y = progress * (size.height + 40) - 20;
      final rot = t * (i.isEven ? 1 : -1) + i * 0.7;

      canvas.save();
      canvas.translate(x, y);
      canvas.rotate(rot);
      petalPaint.color = alphaOf(
        Color.lerp(accent, const Color(0xFFFFE4E6), (i % 3) * 0.3)!,
        (0.28 + (i % 4) * 0.1) * intensity,
      );
      canvas.drawOval(
        Rect.fromCenter(
          center: Offset.zero,
          width: 11 + (i % 3) * 3,
          height: 6,
        ),
        petalPaint,
      );
      canvas.restore();
    }
  }

  @override
  bool shouldRepaint(covariant _BootScenePainter oldDelegate) {
    return oldDelegate.theme != theme ||
        oldDelegate.accent != accent ||
        oldDelegate.intensity != intensity ||
        oldDelegate.touchPoint != touchPoint;
  }
}
