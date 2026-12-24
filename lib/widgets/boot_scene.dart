import 'package:material_ui/material_ui.dart';

import '../core/theme.dart';

/// Quiet startup backdrop used while a container is opening and in previews.
/// It deliberately stays static so an unavailable game never leaves a busy
/// animation of lines and rings on screen.
class BootSceneBackdrop extends StatelessWidget {
  const BootSceneBackdrop({super.key, required this.accent});

  final Color accent;

  @override
  Widget build(BuildContext context) {
    final tint = alphaOf(accent, .16);
    final deep = Color.lerp(const Color(0xFF0B1014), accent, .12)!;
    return DecoratedBox(
      decoration: BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [deep, const Color(0xFF06080B)],
        ),
      ),
      child: DecoratedBox(
        decoration: BoxDecoration(
          gradient: RadialGradient(
            center: const Alignment(-.55, -.7),
            radius: 1.35,
            colors: [tint, Colors.transparent],
          ),
        ),
      ),
    );
  }
}
