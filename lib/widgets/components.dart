import 'dart:io';

import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../core/models.dart';
import '../core/theme.dart';

String errorMessage(Object error, String action) => switch (error) {
  FormatException(:final message) || StateError(:final message) => message,
  PlatformException(:final message?) => message,
  SocketException() || HttpException() => '网络连接失败，请稍后重试',
  FileSystemException() => '无法读写文件，请检查文件权限和剩余空间',
  _ => action,
};

void showNotice(BuildContext context, String text, {bool aboveDock = false}) {
  ScaffoldMessenger.of(context)
    ..hideCurrentSnackBar()
    ..showSnackBar(
      SnackBar(
        margin: aboveDock ? const EdgeInsets.fromLTRB(20, 0, 20, 94) : null,
        content: Text(text),
      ),
    );
}

class RoundAction extends StatelessWidget {
  const RoundAction(this.icon, this.label, this.onTap, {super.key});
  final IconData icon;
  final String label;
  final VoidCallback onTap;
  @override
  Widget build(BuildContext context) => IconButton.filled(
    tooltip: label,
    onPressed: onTap,
    style: IconButton.styleFrom(
      foregroundColor: OchaPalette.ink,
      backgroundColor: OchaPalette.card,
      minimumSize: const Size.square(44),
    ),
    icon: Icon(icon, size: 24),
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
  Widget build(BuildContext context) => Container(
    padding: padding,
    decoration: BoxDecoration(
      color: OchaPalette.card,
      borderRadius: BorderRadius.circular(radius),
      boxShadow: OchaPalette.shadow,
    ),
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
    ('模块', Icons.memory_rounded),
    ('设置', Icons.settings_rounded),
  ];

  @override
  Widget build(BuildContext context) {
    final accent = Theme.of(context).colorScheme.primary;
    // Keep a single, fully painted stadium throughout the tab animation.
    return DecoratedBox(
      decoration: const ShapeDecoration(
        color: OchaPalette.card,
        shape: StadiumBorder(),
        shadows: OchaPalette.shadow,
      ),
      child: ClipRRect(
        borderRadius: BorderRadius.circular(100),
        child: Material(
          type: MaterialType.transparency,
          child: Padding(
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
          ),
        ),
      ),
    );
  }
}

Future<T?> showOchaSheet<T>(BuildContext context, Widget child) =>
    showModalBottomSheet<T>(
      context: context,
      useSafeArea: true,
      isScrollControlled: true,
      builder: (context) => SafeArea(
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
        fillColor: OchaPalette.card,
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
