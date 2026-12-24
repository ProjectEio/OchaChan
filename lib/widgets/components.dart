import 'dart:io';
import 'dart:ui' as ui;

import 'package:material_ui/material_ui.dart';
import 'package:video_player/video_player.dart';

import '../core/background.dart';
import '../core/models.dart';
import '../core/theme.dart';

export 'notice.dart';

class LiquidBackdrop extends StatefulWidget {
  const LiquidBackdrop({
    super.key,
    required this.child,
    this.backgroundPath,
    this.backgroundType,
    this.backgroundOpacity = .34,
  });

  final Widget child;
  final String? backgroundPath;
  final OchaBackgroundType? backgroundType;
  final double backgroundOpacity;

  @override
  State<LiquidBackdrop> createState() => _LiquidBackdropState();
}

class _LiquidBackdropState extends State<LiquidBackdrop> {
  VideoPlayerController? _video;

  @override
  void initState() {
    super.initState();
    _prepareVideo();
  }

  @override
  void didUpdateWidget(covariant LiquidBackdrop oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.backgroundPath != widget.backgroundPath ||
        oldWidget.backgroundType != widget.backgroundType) {
      _disposeVideo();
      _prepareVideo();
    }
  }

  Future<void> _prepareVideo() async {
    final path = widget.backgroundPath;
    if (path == null || widget.backgroundType != OchaBackgroundType.video)
      return;
    final controller = VideoPlayerController.file(File(path));
    _video = controller;
    try {
      await controller.initialize();
      await controller.setLooping(true);
      await controller.setVolume(0);
      if (!mounted || !identical(_video, controller)) return;
      await controller.play();
      setState(() {});
    } on Exception {
      if (identical(_video, controller)) _disposeVideo();
    }
  }

  void _disposeVideo() {
    final controller = _video;
    _video = null;
    controller?.dispose();
  }

  @override
  void dispose() {
    _disposeVideo();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final accent = Theme.of(context).colorScheme.primary;
    final imagePath = widget.backgroundPath;
    final video = _video;
    return DecoratedBox(
      decoration: BoxDecoration(
        color: OchaPalette.canvas,
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [
            Color.alphaBlend(alphaOf(accent, .13), const Color(0xFFEFF3FB)),
            const Color(0xFFF5F1F8),
            Color.alphaBlend(alphaOf(accent, .08), const Color(0xFFF0F3F9)),
          ],
        ),
      ),
      child: Stack(
        fit: StackFit.expand,
        children: [
          if (imagePath != null &&
              widget.backgroundType == OchaBackgroundType.image)
            Opacity(
              opacity: widget.backgroundOpacity,
              child: Image.file(File(imagePath), fit: BoxFit.cover),
            ),
          if (video != null && video.value.isInitialized)
            Opacity(
              opacity: widget.backgroundOpacity,
              child: FittedBox(
                fit: BoxFit.cover,
                child: SizedBox(
                  width: video.value.size.width,
                  height: video.value.size.height,
                  child: VideoPlayer(video),
                ),
              ),
            ),
          IgnorePointer(
            child: DecoratedBox(
              decoration: BoxDecoration(
                gradient: LinearGradient(
                  begin: Alignment.topCenter,
                  end: Alignment.bottomCenter,
                  colors: [
                    Colors.white.withAlpha(62),
                    Colors.white.withAlpha(18),
                    Colors.white.withAlpha(46),
                  ],
                ),
              ),
            ),
          ),
          IgnorePointer(
            child: Stack(
              children: [
                _LiquidGlow(color: accent, size: 320, top: -126, right: -108),
                _LiquidGlow(
                  color: Theme.of(context).colorScheme.secondary,
                  size: 360,
                  bottom: 44,
                  left: -166,
                ),
              ],
            ),
          ),
          widget.child,
        ],
      ),
    );
  }
}

class _LiquidGlow extends StatelessWidget {
  const _LiquidGlow({
    required this.color,
    required this.size,
    this.top,
    this.right,
    this.bottom,
    this.left,
  });

  final Color color;
  final double size;
  final double? top;
  final double? right;
  final double? bottom;
  final double? left;

  @override
  Widget build(BuildContext context) => Positioned(
    top: top,
    right: right,
    bottom: bottom,
    left: left,
    child: ImageFiltered(
      imageFilter: ui.ImageFilter.blur(sigmaX: 32, sigmaY: 32),
      child: DecoratedBox(
        decoration: BoxDecoration(
          shape: BoxShape.circle,
          color: alphaOf(color, .28),
        ),
        child: SizedBox.square(dimension: size),
      ),
    ),
  );
}

class GlassSurface extends StatelessWidget {
  const GlassSurface({
    super.key,
    required this.child,
    this.padding = EdgeInsets.zero,
    this.radius = 28,
    this.blur = 18,
    this.tint = const Color(0xAFFFFFFF),
    this.borderColor = const Color(0xB8FFFFFF),
    this.shadow = OchaPalette.shadow,
  });

  final Widget child;
  final EdgeInsetsGeometry padding;
  final double radius;
  final double blur;
  final Color tint;
  final Color borderColor;
  final List<BoxShadow> shadow;

  @override
  Widget build(BuildContext context) {
    final shape = BorderRadius.circular(radius);
    final accent = Theme.of(context).colorScheme.primary;
    final glassTint = Color.alphaBlend(alphaOf(accent, .045), tint);
    return ClipRRect(
      borderRadius: shape,
      child: BackdropFilter.grouped(
        filter: ui.ImageFilter.blur(sigmaX: blur, sigmaY: blur),
        child: DecoratedBox(
          decoration: BoxDecoration(
            color: glassTint,
            gradient: LinearGradient(
              begin: Alignment.topLeft,
              end: Alignment.bottomRight,
              colors: [
                Color.alphaBlend(const Color(0x18FFFFFF), glassTint),
                glassTint,
                Color.alphaBlend(const Color(0x0AFFFFFF), glassTint),
              ],
            ),
            borderRadius: shape,
            border: Border.all(color: borderColor),
            boxShadow: shadow,
          ),
          child: Stack(
            children: [
              Padding(padding: padding, child: child),
              Positioned(
                top: 0,
                left: radius * .55,
                right: radius * .55,
                child: IgnorePointer(
                  child: DecoratedBox(
                    decoration: BoxDecoration(
                      border: Border(
                        top: BorderSide(
                          color: Colors.white.withAlpha(190),
                          width: 1.2,
                        ),
                      ),
                    ),
                    child: const SizedBox(height: 1),
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class RoundAction extends StatelessWidget {
  const RoundAction(this.icon, this.label, this.onTap, {super.key});
  final IconData icon;
  final String label;
  final VoidCallback? onTap;
  @override
  Widget build(BuildContext context) => GlassSurface(
    radius: 22,
    child: IconButton(
      tooltip: label,
      onPressed: onTap,
      style: IconButton.styleFrom(
        foregroundColor: OchaPalette.ink,
        backgroundColor: Colors.transparent,
        minimumSize: const Size.square(44),
      ),
      icon: Icon(icon, size: 24),
    ),
  );
}

class OchaPage extends StatelessWidget {
  const OchaPage({
    super.key,
    required this.title,
    required this.children,
    this.action,
  });

  final String title;
  final List<Widget> children;
  final Widget? action;

  @override
  Widget build(BuildContext context) {
    return ListView(
      key: PageStorageKey(title),
      keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
      physics: const AlwaysScrollableScrollPhysics(),
      padding: EdgeInsets.fromLTRB(
        16,
        10,
        16,
        100 + MediaQuery.paddingOf(context).bottom,
      ),
      children: [
        Row(
          children: [
            Expanded(
              child: Text(
                title,
                style: Theme.of(context).textTheme.headlineMedium,
              ),
            ),
            if (action != null) action! else const SizedBox(height: 46),
          ],
        ),
        const SizedBox(height: 24),
        for (final child in children) ...[child, const SizedBox(height: 9)],
      ],
    );
  }
}

class Pressable extends StatefulWidget {
  const Pressable({
    super.key,
    required this.child,
    required this.onTap,
    this.label,
    this.selected,
    this.onLongPress,
    this.scale = 0.97,
  });
  final Widget child;
  final VoidCallback onTap;
  final String? label;
  final bool? selected;
  final VoidCallback? onLongPress;
  final double scale;

  @override
  State<Pressable> createState() => _PressableState();
}

class _PressableState extends State<Pressable> {
  bool _pressed = false;
  @override
  Widget build(BuildContext context) {
    return Semantics(
      button: true,
      label: widget.label,
      selected: widget.selected,
      child: InkWell(
        borderRadius: BorderRadius.circular(24),
        onTap: widget.onTap,
        onLongPress: widget.onLongPress,
        onHighlightChanged: (v) => setState(() => _pressed = v),
        splashColor: Colors.transparent,
        highlightColor: Colors.transparent,
        child: AnimatedScale(
          scale: _pressed ? widget.scale : 1.0,
          duration: Duration(milliseconds: _pressed ? 80 : 200),
          curve: _pressed ? Curves.easeOutCubic : Curves.easeOutBack,
          child: widget.child,
        ),
      ),
    );
  }
}

class SurfaceCard extends StatelessWidget {
  const SurfaceCard({
    super.key,
    required this.child,
    this.padding = const EdgeInsets.all(20),
    this.radius = 34,
  });
  final Widget child;
  final EdgeInsetsGeometry padding;
  final double radius;

  @override
  Widget build(BuildContext context) => GlassSurface(
    padding: padding,
    radius: radius,
    child: Material(type: MaterialType.transparency, child: child),
  );
}

class SectionTitle extends StatelessWidget {
  const SectionTitle(this.icon, this.title, {super.key, this.trailing});
  final IconData icon;
  final String title;
  final Widget? trailing;

  @override
  Widget build(BuildContext context) => Row(
    children: [
      Icon(icon, size: 19, color: OchaPalette.secondary),
      const SizedBox(width: 9),
      Expanded(child: Text(title, style: sectionStyle)),
      if (trailing != null) trailing!,
    ],
  );
}

class TouchSelector extends StatelessWidget {
  const TouchSelector({
    super.key,
    required this.preset,
    required this.color,
    required this.onChanged,
  });
  final TouchPreset preset;
  final Color color;
  final ValueChanged<TouchPreset> onChanged;

  @override
  Widget build(BuildContext context) => Row(
    children: [
      for (final option in TouchPreset.values) ...[
        if (option.index > 0) const SizedBox(width: 4),
        Expanded(child: _segment(option)),
      ],
    ],
  );

  Widget _segment(TouchPreset option) {
    final active = preset == option;
    final foreground = active ? Colors.white : OchaPalette.secondary;
    const end = Radius.circular(32);
    const inner = Radius.circular(13);
    return Pressable(
      selected: active,
      onTap: () => onChanged(option),
      child: AnimatedContainer(
        duration: shortMotion,
        curve: Curves.easeOutCubic,
        decoration: BoxDecoration(
          color: active ? color : OchaPalette.inset,
          borderRadius: BorderRadius.horizontal(
            left: active || option == TouchPreset.values.first ? end : inner,
            right: active || option == TouchPreset.values.last ? end : inner,
          ),
        ),
        padding: const EdgeInsets.symmetric(vertical: 7, horizontal: 4),
        child: Column(
          children: [
            Icon(option.icon, size: 19, color: foreground),
            const SizedBox(height: 3),
            FittedBox(
              fit: BoxFit.scaleDown,
              child: Text(
                option.label,
                style: TextStyle(
                  fontSize: 13,
                  height: 1.25,
                  fontWeight: FontWeight.w700,
                  color: foreground,
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class OchaDock extends StatelessWidget {
  const OchaDock({super.key, required this.index, required this.onSelect});
  final int index;
  final ValueChanged<int> onSelect;

  static const tabs = [
    ('容器', Icons.dashboard_rounded),
    ('插件', Icons.extension_rounded),
    ('工坊', Icons.storefront_rounded),
    ('设置', Icons.settings_rounded),
  ];

  @override
  Widget build(BuildContext context) {
    final accent = Theme.of(context).colorScheme.primary;
    return GlassSurface(
      radius: 100,
      padding: const EdgeInsets.all(4),
      child: Stack(
        children: [
          Positioned.fill(
            child: AnimatedAlign(
              duration: const Duration(milliseconds: 300),
              curve: Curves.easeOutQuart,
              alignment: Alignment(-1 + 2 * index / (tabs.length - 1), 0),
              child: FractionallySizedBox(
                widthFactor: 1.08 / tabs.length,
                heightFactor: 1,
                child: const DecoratedBox(
                  decoration: ShapeDecoration(
                    shape: StadiumBorder(),
                    color: OchaPalette.inset,
                  ),
                ),
              ),
            ),
          ),
          Row(
            children: [
              for (final (i, tab) in tabs.indexed)
                Expanded(
                  child: Pressable(
                    selected: i == index,
                    onTap: () => onSelect(i),
                    child: Padding(
                      padding: const EdgeInsets.symmetric(
                        vertical: 6,
                        horizontal: 4,
                      ),
                      child: Column(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          AnimatedScale(
                            scale: i == index ? 1.06 : 1,
                            duration: shortMotion,
                            child: Icon(
                              tab.$2,
                              size: 26,
                              color: i == index
                                  ? accent
                                  : OchaPalette.secondary,
                            ),
                          ),
                          const SizedBox(height: 2),
                          FittedBox(
                            fit: BoxFit.scaleDown,
                            child: Text(
                              tab.$1,
                              style: TextStyle(
                                fontSize: 11,
                                height: 1.3,
                                fontWeight: FontWeight.w700,
                                color: i == index
                                    ? accent
                                    : OchaPalette.secondary,
                              ),
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                ),
            ],
          ),
        ],
      ),
    );
  }
}

Future<T?> showOchaSheet<T>(BuildContext context, Widget child) =>
    showModalBottomSheet<T>(
      context: context,
      useSafeArea: true,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      barrierColor: const Color(0x52000000),
      clipBehavior: Clip.antiAlias,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(32)),
      ),
      builder: (context) => GlassSurface(
        radius: 32,
        tint: const Color(0xEBFEFDFE),
        child: Material(
          type: MaterialType.transparency,
          child: SafeArea(
            top: false,
            child: Padding(
              padding: EdgeInsets.only(
                bottom: MediaQuery.viewInsetsOf(context).bottom,
              ),
              child: SingleChildScrollView(
                padding: const EdgeInsets.fromLTRB(22, 0, 22, 24),
                child: child,
              ),
            ),
          ),
        ),
      ),
    );

class SearchBox extends StatelessWidget {
  const SearchBox({
    super.key,
    required this.hint,
    required this.controller,
    required this.onChanged,
    this.onCancel,
    this.autofocus = true,
  });
  final String hint;
  final TextEditingController controller;
  final ValueChanged<String> onChanged;
  final VoidCallback? onCancel;
  final bool autofocus;

  @override
  Widget build(BuildContext context) {
    final field = TextField(
      controller: controller,
      autofocus: autofocus,
      autocorrect: false,
      enableSuggestions: false,
      onChanged: onChanged,
      textInputAction: TextInputAction.search,
      onTapOutside: (_) => FocusScope.of(context).unfocus(),
      decoration: InputDecoration(
        prefixIcon: const Icon(Icons.search_rounded),
        hintText: hint,
        fillColor: const Color(0xCFFFFFFF),
        suffixIcon: controller.text.isEmpty
            ? null
            : IconButton(
                tooltip: '清空搜索',
                icon: const Icon(Icons.close_rounded),
                onPressed: () {
                  controller.clear();
                  onChanged('');
                },
              ),
      ),
    );
    if (onCancel == null) return field;
    return Row(
      children: [
        Expanded(child: field),
        TextButton(onPressed: onCancel, child: const Text('取消')),
      ],
    );
  }
}
