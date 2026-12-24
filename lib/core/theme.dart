import 'package:material_ui/material_ui.dart';

Color alphaOf(Color color, double opacity) =>
    color.withAlpha((opacity.clamp(0.0, 1.0) * 255).round());

enum OchaAccentPreset {
  blue('晴蓝', Color(0xFF007BFA), Color(0xFF0062CB)),
  matcha('抹茶', Color(0xFF008568), Color(0xFF006B52)),
  glacier('冰川', Color(0xFF007FA9), Color(0xFF006787)),
  amber('琥珀', Color(0xFFC15D00), Color(0xFF984600)),
  sakura('樱粉', Color(0xFFCF436C), Color(0xFFAE2850));

  const OchaAccentPreset(this.label, this.primary, this.deep);
  final String label;
  final Color primary;
  final Color deep;
}

abstract final class OchaPalette {
  static const canvas = Color(0xFFEFEFF1);
  static const card = Color(0xFFFEFDFE);
  static const inset = Color(0xFFF0F0F3);
  static const mutedFill = Color(0xFFE6E4E7);
  static const ink = Color(0xFF191B23);
  static const secondary = Color(0xFF424752);
  static const muted = Color(0xFF636875);
  static const line = Color(0xFFE3E1E6);
  static const danger = Color(0xFFBE3049);
  static const shadow = [
    BoxShadow(color: Color(0x0D302637), blurRadius: 16, offset: Offset(0, 5)),
    BoxShadow(color: Color(0x08302637), blurRadius: 3, offset: Offset(0, 1)),
  ];
}

const _buttonStyle = TextStyle(fontSize: 15, fontWeight: FontWeight.w700);
const sectionStyle = TextStyle(
  fontSize: 15.5,
  height: 1.35,
  fontWeight: FontWeight.w700,
  color: OchaPalette.ink,
);
const titleStyle = TextStyle(
  fontSize: 15,
  height: 1.35,
  fontWeight: FontWeight.w700,
  color: OchaPalette.ink,
);
const noteStyle = TextStyle(
  fontSize: 13,
  height: 1.45,
  color: OchaPalette.secondary,
);
const shortMotion = Duration(milliseconds: 220);

ThemeData buildOchaTheme(OchaAccentPreset accent) {
  final scheme = ColorScheme.fromSeed(seedColor: accent.primary).copyWith(
    primary: accent.primary,
    onPrimary: Colors.white,
    secondary: accent.deep,
    surface: OchaPalette.card,
    onSurface: OchaPalette.ink,
    onSurfaceVariant: OchaPalette.secondary,
    surfaceTint: Colors.transparent,
    outlineVariant: OchaPalette.line,
    error: OchaPalette.danger,
  );
  final inputBorder = OutlineInputBorder(
    borderSide: BorderSide.none,
    borderRadius: BorderRadius.circular(18),
  );
  return ThemeData(
    colorScheme: scheme,
    scaffoldBackgroundColor: OchaPalette.canvas,
    dividerColor: OchaPalette.line,
    textTheme: const TextTheme(
      headlineMedium: TextStyle(
        fontSize: 24,
        fontWeight: FontWeight.w800,
        color: OchaPalette.ink,
      ),
      titleLarge: TextStyle(
        fontSize: 21,
        fontWeight: FontWeight.w800,
        color: OchaPalette.ink,
      ),
      titleMedium: titleStyle,
      bodyMedium: TextStyle(fontSize: 14, height: 1.4, color: OchaPalette.ink),
    ),
    iconTheme: const IconThemeData(color: OchaPalette.secondary),
    filledButtonTheme: FilledButtonThemeData(
      style: FilledButton.styleFrom(
        minimumSize: const Size(64, 48),
        textStyle: _buttonStyle,
      ),
    ),
    textButtonTheme: TextButtonThemeData(
      style: TextButton.styleFrom(
        foregroundColor: accent.deep,
        textStyle: _buttonStyle.copyWith(fontSize: 14),
      ),
    ),
    inputDecorationTheme: InputDecorationThemeData(
      filled: true,
      fillColor: const Color(0xCFF8F7FC),
      contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 15),
      hintStyle: const TextStyle(color: OchaPalette.muted, fontSize: 14),
      border: inputBorder,
      focusedBorder: inputBorder.copyWith(
        borderSide: BorderSide(color: accent.primary, width: 1.5),
      ),
      errorBorder: inputBorder.copyWith(
        borderSide: const BorderSide(color: OchaPalette.danger),
      ),
    ),
    bottomSheetTheme: const BottomSheetThemeData(
      backgroundColor: Color(0xEBFEFDFE),
      showDragHandle: true,
      dragHandleColor: Color(0xFFCBC9CF),
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(32)),
      ),
    ),
    snackBarTheme: SnackBarThemeData(
      behavior: SnackBarBehavior.floating,
      backgroundColor: OchaPalette.ink,
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(20)),
    ),
    switchTheme: SwitchThemeData(
      trackOutlineColor: const WidgetStatePropertyAll(Colors.transparent),
      trackColor: WidgetStateProperty.resolveWith(
        (s) => s.contains(WidgetState.selected)
            ? accent.primary
            : const Color(0xFFD4D6DD),
      ),
      thumbColor: const WidgetStatePropertyAll(Colors.white),
      thumbIcon: const WidgetStatePropertyAll(Icon(Icons.circle, size: 0)),
    ),
    sliderTheme: SliderThemeData(
      activeTrackColor: accent.primary,
      inactiveTrackColor: OchaPalette.mutedFill,
      thumbColor: accent.primary,
      overlayColor: alphaOf(accent.primary, 0.12),
      trackHeight: 5,
    ),
  );
}
