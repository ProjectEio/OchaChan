import 'dart:io';
import 'dart:math' as math;

import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/theme.dart';

class FolderCover extends StatelessWidget {
  const FolderCover({super.key, required this.items});
  final List<OchaContainer> items;

  @override
  Widget build(BuildContext context) => AspectRatio(
    aspectRatio: 3 / 4,
    child: LayoutBuilder(
      builder: (_, box) {
        final gap = box.maxWidth * .059;
        final corners = BorderRadius.circular(box.maxWidth * .092);
        return DecoratedBox(
          decoration: BoxDecoration(
            color: OchaPalette.card,
            borderRadius: corners,
            boxShadow: OchaPalette.shadow,
          ),
          child: Padding(
            padding: EdgeInsets.symmetric(
              horizontal: gap,
              vertical: gap * 1.32,
            ),
            child: Column(
              children: [
                for (int row = 0; row < 2; row++) ...[
                  if (row == 1) SizedBox(height: gap * 1.32),
                  Expanded(
                    child: Row(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        for (int i = row * 2; i < row * 2 + 2; i++) ...[
                          if (i.isOdd) SizedBox(width: gap),
                          Expanded(
                            child: i < items.length
                                ? ContainerCover(
                                    items[i].bootTheme,
                                    id: items[i].id,
                                    coverPath: items[i].coverPath,
                                    radius: gap * .65,
                                  )
                                : DecoratedBox(
                                    decoration: BoxDecoration(
                                      color: OchaPalette.inset,
                                      borderRadius: BorderRadius.circular(
                                        gap * .65,
                                      ),
                                    ),
                                  ),
                          ),
                        ],
                      ],
                    ),
                  ),
                ],
              ],
            ),
          ),
        );
      },
    ),
  );
}

/// A locally rendered cover, stable across launches and shared by the shelf and market.
class ContainerCover extends StatelessWidget {
  const ContainerCover(
    this.scene, {
    super.key,
    required this.id,
    this.radius = 12,
    this.coverPath,
  });
  final BootSceneTheme scene;
  final String id;
  final double radius;
  final String? coverPath;

  @override
  Widget build(BuildContext context) {
    final corners = BorderRadius.circular(radius);

    return AspectRatio(
      aspectRatio: 3 / 4,
      child: DecoratedBox(
        decoration: BoxDecoration(
          borderRadius: corners,
          boxShadow: const [
            BoxShadow(
              color: Color(0x1E16273D),
              blurRadius: 12,
              offset: Offset(0, 5),
            ),
            BoxShadow(
              color: Color(0x1216273D),
              blurRadius: 2,
              offset: Offset(0, 1),
            ),
          ],
        ),
        child: ClipRRect(
          borderRadius: corners,
          child: RepaintBoundary(
            child: coverPath == null
                ? CustomPaint(painter: _Illustration(scene, id.hashCode))
                : Image.file(
                    File(coverPath!),
                    fit: BoxFit.cover,
                    errorBuilder: (_, _, _) => const Center(
                      child: Icon(
                        Icons.broken_image_outlined,
                        semanticLabel: '封面加载失败',
                      ),
                    ),
                  ),
          ),
        ),
      ),
    );
  }
}

class _Illustration extends CustomPainter {
  const _Illustration(this.scene, this.seed);
  final BootSceneTheme scene;
  final int seed;

  @override
  void paint(Canvas canvas, Size size) {
    canvas.save();
    canvas.scale(size.width / 120, size.height / 160);
    final random = math.Random(seed);
    final draw = _CoverArt(canvas, random);
    switch (scene) {
      case BootSceneTheme.matchaWave:
        draw.mountains();
      case BootSceneTheme.neonPulse:
        draw.city();
      case BootSceneTheme.crtTerminal:
        draw.space();
      case BootSceneTheme.sakuraDrift:
        draw.mountains(pink: true);
    }
    const rect = Rect.fromLTWH(0, 0, 120, 160);
    canvas.drawRect(
      rect,
      Paint()
        ..shader = const LinearGradient(
          colors: [
            Color(0x26000000),
            Color(0x12FFFFFF),
            Color(0x1B000000),
            Color(0x00FFFFFF),
          ],
          stops: [0, .022, .041, .07],
        ).createShader(rect),
    );
    canvas.restore();
  }

  @override
  bool shouldRepaint(_Illustration old) =>
      scene != old.scene || seed != old.seed;
}

class _CoverArt {
  _CoverArt(this.canvas, this.rng);
  final Canvas canvas;
  final math.Random rng;
  final paint = Paint();
  static const paper = Color(0xFFFFF8DB);

  void _sky(List<Color> colors) {
    const rect = Rect.fromLTWH(0, 0, 120, 160);
    canvas.drawRect(
      rect,
      Paint()
        ..shader = LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: colors,
        ).createShader(rect),
    );
  }

  void _line(
    double x,
    double y,
    double dx,
    double dy,
    Color color, [
    double stroke = .6,
  ]) {
    canvas.drawLine(
      Offset(x, y),
      Offset(x + dx, y + dy),
      paint
        ..color = color
        ..strokeWidth = stroke,
    );
  }

  void _ridge(
    double height,
    double slope,
    double depth,
    Color color, {
    bool trees = false,
  }) {
    final path = Path()..moveTo(0, 160);
    final phase = rng.nextDouble() * 5;
    for (double x = 0; x <= 120; x += 1.5) {
      final y =
          height +
          slope * (x - 60) +
          depth * math.sin(x * .05 + phase) +
          rng.nextDouble() * 1.8;
      path.lineTo(x, y);
      if (trees) {
        final h = 2 + rng.nextDouble() * 10;
        canvas.drawPath(
          Path()
            ..moveTo(x - 2, y + 2)
            ..lineTo(x, y - h)
            ..lineTo(x + 2, y + 2)
            ..close(),
          paint..color = color,
        );
      }
    }
    canvas.drawPath(
      path
        ..lineTo(120, 160)
        ..close(),
      paint..color = color,
    );
  }

  void _pine(double x, double y, double h, Color color) {
    _line(x, y, 0, -h, color, 1);
    for (var i = 1; i <= 7; i++) {
      final w = h * (.025 + .022 * i);
      final top = y - h + (i - 1) * h * .105;
      canvas.drawPath(
        Path()
          ..moveTo(x, top)
          ..lineTo(x - w, top + h * .26)
          ..lineTo(x, top + h * .23)
          ..lineTo(x + w, top + h * .26)
          ..close(),
        paint..color = color,
      );
    }
  }

  void mountains({bool pink = false}) {
    _sky(
      pink
          ? const [Color(0xffca92af), Color(0xffffe7d9), Color(0xfff5a196)]
          : const [Color(0xff55bfb8), Color(0xffe8f5cf), Color(0xffffdfa5)],
    );
    canvas.drawCircle(const Offset(81, 40), 17, paint..color = paper);
    for (int i = 0; i < 12; i++) {
      final x = rng.nextDouble() * 130 - 10;
      final y = rng.nextDouble() * 45 + 13;
      canvas.drawOval(
        Rect.fromCenter(
          center: Offset(x, y),
          width: 24 + rng.nextDouble() * 36,
          height: 1 + rng.nextDouble() * 2.4,
        ),
        paint..color = alphaOf(paper, .34),
      );
    }
    final mountain = pink ? const Color(0xffa58aa7) : const Color(0xff65a7a2);
    canvas.drawPath(
      Path()
        ..moveTo(-8, 87)
        ..lineTo(20, 68)
        ..lineTo(41, 46)
        ..lineTo(49, 46)
        ..lineTo(64, 60)
        ..lineTo(79, 70)
        ..lineTo(114, 89)
        ..lineTo(-8, 89)
        ..close(),
      paint..color = mountain,
    );
    canvas.drawPath(
      Path()
        ..moveTo(21, 67)
        ..lineTo(41, 46)
        ..lineTo(49, 46)
        ..lineTo(65, 61)
        ..lineTo(54, 56)
        ..lineTo(59, 63)
        ..lineTo(46, 52)
        ..lineTo(43, 60)
        ..lineTo(42, 55)
        ..lineTo(30, 68)
        ..lineTo(33, 60)
        ..close(),
      paint..color = paper,
    );
    for (final p in const [Offset(23, 29), Offset(33, 24), Offset(40, 28)]) {
      _line(p.dx, p.dy, -3, -2, OchaPalette.secondary, .9);
      _line(p.dx, p.dy, 3, -1, OchaPalette.secondary, .9);
    }
    _ridge(
      83,
      -.24,
      5,
      pink ? const Color(0xffbd7a91) : const Color(0xff458987),
    );
    _ridge(
      95,
      .28,
      6,
      pink ? const Color(0xffa66180) : const Color(0xff257674),
      trees: true,
    );
    final dark = pink ? const Color(0xff533351) : const Color(0xff104849);
    _ridge(
      115,
      -.23,
      7,
      pink ? const Color(0xff814365) : const Color(0xff155d5c),
      trees: true,
    );
    _ridge(140, .28, 5, dark, trees: true);
    for (final p in const [
      Offset(5, 143),
      Offset(21, 149),
      Offset(98, 158),
      Offset(113, 149),
    ]) {
      _pine(p.dx, p.dy, 42 + rng.nextDouble() * 32, dark);
    }
    if (pink) {
      for (int i = 0; i < 90; i++) {
        final x = rng.nextDouble() * 120;
        final y = rng.nextDouble() * 160;
        canvas.drawOval(
          Rect.fromCenter(center: Offset(x, y), width: 3, height: 1.9),
          paint
            ..color = i.isOdd
                ? const Color(0xfff9aac6)
                : const Color(0xffffecd9),
        );
      }
    }
  }

  void city() {
    _sky(const [
      Color(0xff482969),
      Color(0xffed6482),
      Color(0xffffb569),
      Color(0xffec5c77),
      Color(0xff412a65),
    ]);
    canvas.drawCircle(
      const Offset(65, 66),
      27,
      paint..color = const Color(0xffffe697),
    );
    for (int i = 0; i < 6; i++) {
      _line(36, 62.0 + i * 4, 58, 0, const Color(0xffffa276), .7 + i * .45);
    }
    for (int layer = 0; layer < 2; layer++) {
      final color = layer == 0
          ? const Color(0xff884373)
          : const Color(0xff36265d);
      for (double x = -2; x < 120;) {
        final width = 4 + rng.nextDouble() * 8;
        final h = 5 + (x - 62).abs() * .65 * rng.nextDouble() + layer * 5;
        canvas.drawRect(
          Rect.fromLTWH(x, 100 - h, width, h + 2),
          paint..color = color,
        );
        if (h > 29) _line(x + width * .5, 100 - h, 0, -9, color, .8);
        for (double dy = 5; dy < h; dy += 4) {
          if (rng.nextBool()) {
            _line(x + 1, 100 - dy, width * .42, 0, const Color(0xffff9781), 1);
          }
        }
        x += width - .4;
      }
    }
    _line(0, 101, 120, 0, const Color(0xff281c50), 3);
    for (int i = 0; i < 90; i++) {
      final x = rng.nextDouble() * 124;
      _line(
        x,
        104 + rng.nextDouble() * 52,
        2 + rng.nextDouble() * 13,
        0,
        alphaOf((x - 60).abs() < 18 ? paper : const Color(0xff281747), .45),
        .35 + rng.nextDouble(),
      );
    }
    const ink = Color(0xff211b43);
    _line(18, 43, 2, 120, ink, 3);
    _line(9, 49, 20, 0, ink, 2);
    for (int i = 0; i < 3; i++) {
      canvas.drawPath(
        Path()
          ..moveTo(-8, 37.0 + i * 5)
          ..lineTo(18, 46.0 + i * 4)
          ..quadraticBezierTo(65, 64.0 + i * 6, 122, 12.0 + i * 6),
        Paint()
          ..style = PaintingStyle.stroke
          ..strokeWidth = .7
          ..color = ink,
      );
    }
    for (double x = 0; x < 120; x += 14) {
      _line(x, 131, 0, 30, ink, 1.7);
    }
    _line(0, 131, 120, 0, ink, 2.5);
    _line(0, 155, 120, 0, ink, 12);
  }

  void space() {
    _sky(const [
      Color(0xff12133d),
      Color(0xff5142a0),
      Color(0xffbc9fef),
      Color(0xff41307c),
    ]);
    for (int i = 0; i < 115; i++) {
      final p = Offset(rng.nextDouble() * 120, rng.nextDouble() * 115);
      canvas.drawCircle(
        p,
        rng.nextDouble() * .85,
        paint..color = Colors.white70,
      );
      if (i % 13 == 0) {
        _line(p.dx - 1.6, p.dy, 3.2, 0, Colors.white70);
        _line(p.dx, p.dy - 2.4, 0, 4.8, Colors.white70);
      }
    }
    _line(15, 41, 26, -24, Colors.white60);
    _line(17, 45, 11, -10, Colors.white38);
    canvas.save();
    canvas.translate(68, 63);
    canvas.rotate(-.42);
    final bounds = Rect.fromCircle(center: Offset.zero, radius: 27);
    final ring = Rect.fromCenter(center: Offset.zero, width: 91, height: 18);
    final stroke = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 3
      ..color = const Color(0xfff9d0c4);
    canvas.drawOval(ring, stroke);
    canvas.drawCircle(
      Offset.zero,
      27,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [Color(0xffffe7c1), Color(0xfff39fc3), Color(0xff7954a4)],
        ).createShader(bounds),
    );
    canvas.drawArc(ring, 0, math.pi, false, stroke);
    canvas.drawArc(
      ring.inflate(3),
      0,
      math.pi,
      false,
      stroke..strokeWidth = .7,
    );
    canvas.restore();
    _ridge(115, .20, 8, const Color(0xff51448e));
    _ridge(129, -.18, 5, const Color(0xff312866), trees: true);
    for (double x = 0; x < 120; x += 6) {
      _pine(
        x,
        162,
        12 + rng.nextDouble() * 18 + (x - 65).abs() * .55,
        const Color(0xff18193f),
      );
    }
    _ridge(152, 0, 4, const Color(0xff18193f));
  }
}
