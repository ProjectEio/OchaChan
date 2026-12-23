import 'package:material_ui/material_ui.dart';

import '../../core/models.dart';
import '../../core/theme.dart';
import '../../widgets/components.dart';
import '../button_layout.dart';

enum ButtonOperation { edit, duplicate, visibility, front, back, remove }

typedef ButtonSelection = ({String id, ButtonOperation operation});

/// Hidden and fully overlapped controls remain accessible here.
Future<ButtonSelection?> manageButtons(
  BuildContext context,
  ButtonLayout layout,
) {
  var filter = '';
  return showOchaSheet<ButtonSelection>(
    context,
    StatefulBuilder(
      builder: (ctx, refresh) {
        void select(OverlayKey button, ButtonOperation operation) =>
            Navigator.pop(ctx, (id: button.id, operation: operation));

        String target(OverlayKey key) => switch (key.pad) {
          final String pad => [
            pad == 'wasd' ? 'W A S D' : '方向键',
            for (final d in PadDirection.values)
              if (key.directions[d.name] case final chord?)
                '${d.label} ${chord.join(" + ")}',
          ].join(' · '),
          _ => key.keys.join(' + '),
        };
        final rows = layout.items.reversed
            .where(
              (key) => '${key.label} ${key.buttonId} ${target(key)}'
                  .toLowerCase()
                  .contains(filter),
            )
            .toList();
        return Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          mainAxisSize: MainAxisSize.min,
          children: [
            Text('管理按键', style: Theme.of(ctx).textTheme.titleLarge),
            const SizedBox(height: 8),
            Text(
              '${layout.items.length} / ${InputSpec.maxButtons}  ·  从上层到下层，点按名称编辑',
              style: noteStyle,
            ),
            const SizedBox(height: 12),
            TextField(
              decoration: const InputDecoration(
                prefixIcon: Icon(Icons.search_rounded),
                hintText: '搜索名称、ID 或动作',
              ),
              onChanged: (s) => refresh(() => filter = s.trim().toLowerCase()),
            ),
            if (rows.isEmpty)
              const Padding(padding: EdgeInsets.all(16), child: Text('没有匹配的按键'))
            else
              ConstrainedBox(
                constraints: BoxConstraints(
                  maxHeight: MediaQuery.sizeOf(ctx).height * .53,
                ),
                child: ListView.builder(
                  primary: false,
                  shrinkWrap: true,
                  itemCount: rows.length,
                  itemBuilder: (_, index) {
                    final button = rows[index];
                    return ListTile(
                      key: ValueKey('manage/${button.buttonId}'),
                      contentPadding: EdgeInsets.zero,
                      title: Text(
                        button.label,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                      ),
                      subtitle: Text(
                        '${target(button)}\n${button.buttonId}',
                        maxLines: 3,
                        overflow: TextOverflow.ellipsis,
                        style: noteStyle,
                      ),
                      isThreeLine: true,
                      onTap: () => select(button, ButtonOperation.edit),
                      trailing: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          IconButton(
                            tooltip: button.hidden ? '显示按键' : '隐藏按键',
                            icon: Icon(
                              button.hidden
                                  ? Icons.visibility_off_outlined
                                  : Icons.visibility_outlined,
                            ),
                            onPressed: () =>
                                select(button, ButtonOperation.visibility),
                          ),
                          PopupMenuButton<ButtonOperation>(
                            tooltip: '按键操作',
                            onSelected: (op) => select(button, op),
                            itemBuilder: (_) => [
                              PopupMenuItem(
                                enabled: layout.canAdd,
                                value: ButtonOperation.duplicate,
                                child: const Text('复制按键'),
                              ),
                              PopupMenuItem(
                                enabled: layout.items.last.id != button.id,
                                value: ButtonOperation.front,
                                child: const Text('移到最上层'),
                              ),
                              PopupMenuItem(
                                enabled: layout.items.first.id != button.id,
                                value: ButtonOperation.back,
                                child: const Text('移到最下层'),
                              ),
                              const PopupMenuItem(
                                value: ButtonOperation.remove,
                                child: Text(
                                  '删除按键',
                                  style: TextStyle(color: OchaPalette.danger),
                                ),
                              ),
                            ],
                          ),
                        ],
                      ),
                    );
                  },
                ),
              ),
          ],
        );
      },
    ),
  );
}
