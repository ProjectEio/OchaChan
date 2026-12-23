import 'package:material_ui/material_ui.dart';

import '../core/store.dart';
import '../core/theme.dart';
import 'components.dart';

Future<bool> confirmRemoval(
  BuildContext context,
  String title,
  String message,
  String action,
) async {
  return await showDialog<bool>(
        context: context,
        builder: (context) => AlertDialog(
          title: Text(title, style: Theme.of(context).textTheme.titleLarge),
          content: Text(message),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(context),
              child: const Text('取消'),
            ),
            TextButton(
              onPressed: () => Navigator.pop(context, true),
              child: Text(
                action,
                style: const TextStyle(color: OchaPalette.danger),
              ),
            ),
          ],
        ),
      ) ??
      false;
}

Future<String?> editGroup(
  BuildContext context,
  OchaStore store, [
  String? original,
  bool persist = true,
]) {
  final key = GlobalKey<FormState>();
  String value = original ?? '';
  return showOchaSheet<String>(
    context,
    Builder(
      builder: (context) {
        void submit() {
          if (!key.currentState!.validate()) return;
          if (!persist || store.saveGroup(value, original: original)) {
            Navigator.pop(context, value.trim());
          }
        }

        return Form(
          key: key,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            mainAxisSize: MainAxisSize.min,
            children: [
              Text(
                original == null ? '新建分组' : '重命名分组',
                style: Theme.of(context).textTheme.titleLarge,
              ),
              const SizedBox(height: 18),
              TextFormField(
                initialValue: value,
                maxLength: 16,
                autofocus: true,
                textInputAction: TextInputAction.done,
                decoration: const InputDecoration(hintText: '分组名称'),
                validator: (v) =>
                    store.validateGroup(v ?? '', original: original),
                onChanged: (v) => value = v,
                onFieldSubmitted: (_) => submit(),
              ),
              const SizedBox(height: 12),
              FilledButton(onPressed: submit, child: const Text('保存')),
            ],
          ),
        );
      },
    ),
  );
}

Future<void> deleteGroupWithConfirmation(
  BuildContext context,
  OchaStore store,
  String group,
) async {
  final ok = await confirmRemoval(
    context,
    '删除「$group」？',
    '组内的容器将移至「未分组」。',
    '删除',
  );
  if (ok && context.mounted) store.deleteGroup(group);
}

Future<String?> chooseGroup(
  BuildContext context,
  OchaStore store, {
  bool moving = false,
}) {
  if (!moving && store.groups.isEmpty) return editGroup(context, store);
  return showOchaSheet<String>(
    context,
    ListenableBuilder(
      listenable: store,
      builder: (context, _) => Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        mainAxisSize: MainAxisSize.min,
        children: [
          Text(
            moving ? '移至分组' : '管理分组',
            style: Theme.of(context).textTheme.titleLarge,
          ),
          const SizedBox(height: 12),
          ListTile(
            contentPadding: EdgeInsets.zero,
            leading: Icon(
              Icons.create_new_folder_outlined,
              color: store.accent.primary,
            ),
            title: Text(
              '新建分组',
              style: titleStyle.copyWith(color: store.accent.deep),
            ),
            onTap: () async {
              final name = await editGroup(context, store);
              if (context.mounted && name != null) Navigator.pop(context, name);
            },
          ),
          for (final group in [
            ...store.groups,
            if (moving) OchaStore.ungrouped,
          ])
            ListTile(
              contentPadding: EdgeInsets.zero,
              leading: const Icon(Icons.folder_outlined),
              title: Text(group, style: titleStyle),
              onTap: () => Navigator.pop(context, group),
              trailing: moving
                  ? const Icon(Icons.chevron_right_rounded)
                  : Row(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        IconButton(
                          tooltip: '重命名',
                          icon: const Icon(Icons.edit_outlined, size: 21),
                          onPressed: () => editGroup(context, store, group),
                        ),
                        IconButton(
                          tooltip: '删除分组',
                          icon: const Icon(
                            Icons.delete_outline_rounded,
                            size: 22,
                          ),
                          onPressed: () => deleteGroupWithConfirmation(
                            context,
                            store,
                            group,
                          ),
                        ),
                      ],
                    ),
            ),
        ],
      ),
    ),
  );
}
