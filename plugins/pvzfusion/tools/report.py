"""Cross-check both compile passes and expose the original game entry path failures."""

import csv
import json
from collections import Counter
from pathlib import Path

BASE = Path(__file__).resolve().parents[3] / 'build/pvzfusion'
OUT = BASE / 'resolved'


def main():
    metadata = json.loads((BASE / 'dump/script.json').read_text(encoding='utf-8-sig'))
    summary = json.loads((OUT / 'summary.json').read_text())
    with (OUT / 'results.tsv').open(encoding='utf8') as f:
        results = {
            int(row['RVA'], 16): row for row in csv.DictReader(f, delimiter='\t', quoting=csv.QUOTE_NONE)
        }
    listed = set(metadata['Addresses'])
    if not listed.issubset(results):
        raise ValueError('Missing IL2CPP addresses')
    counts = Counter(results[a]['status'] for a in listed)
    labels = (
        'GameAPP$$Awake',
        'GameAPP$$Start',
        'GameAPP$$Update',
        'Board$$Start',
        'Board$$Update',
        'MixData$$InitMixData',
        'MixData$$TryGetMix',
        'Plant$$Update',
        'Zombie$$Update',
        'GridManager$$GetColumnFromX',
        'GridManager$$GetRowFromYNormal',
        'Zombie$$get_CurrentAllHealth',
        'Zombie$$get_TotalAllHealth',
        'Zombie$$get_Alive',
        'Brain$$TakeDamage',
    )
    named = {}
    with (OUT / 'methods.tsv').open('w', encoding='utf8', newline='\n') as dest:
        print('RVA\tmethod\tstatus\tjumpout\tdiagnostic', file=dest)
        for item in metadata['ScriptMethod']:
            rva, name = item['Address'], item['Name']
            status = results[rva]
            print(
                f"0x{rva:08X}\t{name}\t{status['status']}\t{status['jumpout']}\t{status['diagnostic']}",
                file=dest,
            )
            if name in labels:
                named[name] = status
    with (OUT / 'REPORT.md').open('w', encoding='utf8', newline='\n') as out:
        print('# 融合版 4.2 的 IDA 直编结果\n', file=out)
        print(
            f"Il2CppDumper 记录了 {len(metadata['ScriptMethod']):,} 条方法。按地址合并后，加上其余调用入口，共检查 {len(listed):,} 个地址。\n",
            file=out,
        )
        direct = BASE / 'direct-symbols.txt'
        if direct.is_file():
            exported = sum(b' T ' in line for line in direct.read_bytes().splitlines())
            print('## 首轮独立链接\n', file=out)
            print(
                f'[ARM64 子集库](../libpvzfusion_direct.so) 导出 {exported:,} 个函数。'
                '该库仅用于函数验证，不能直接加载完整游戏。详见[动态符号](../direct-symbols.txt)。\n',
                file=out,
            )
        print('## 补充原始声明后按 C11 编译\n', file=out)
        print('两轮处理相同的地址，数量有重叠。下表只统计第二轮。\n', file=out)
        print('| 范围 | 地址数 | 生成目标代码 | 编译失败 | 导出失败 |', file=out)
        print('|---|---:|---:|---:|---:|', file=out)
        for key, label in [('methods', '方法'), ('invokers', '其他调用入口'), ('runtime', '额外运行库依赖')]:
            g = Counter(summary['groups'][key])
            print(
                f"| {label} | {sum(g.values()):,} | {g['object']:,} | {g['compile_failed']:,} | {g['decompile_failed']:,} |",
                file=out,
            )
        print(
            f"\n在 Dumper 的地址表中，{counts['object']:,} 个地址生成了 ARM64 目标代码。"
            f"包含额外依赖的合并文件为 [GameAssembly.arm64.o](GameAssembly.arm64.o)。"
            "这些目标代码仅通过编译和原文一致性检查，未逐项执行。",
            file=out,
        )
        if not summary['native_link']:
            prefix = 'ld.lld: error: undefined symbol: '
            missing = {
                line[len(prefix) :].strip()
                for line in (OUT / 'link.log').read_text(encoding='utf8').splitlines()
                if line.startswith(prefix)
            }
            (OUT / 'missing-symbols.txt').write_text('\n'.join(sorted(missing)) + '\n', encoding='utf8')
            print(
                f"\n**动态库链接失败，游戏无法启动。** 合并目标文件引用了 {summary['unresolved']:,} 个外部符号。"
                f"链接器报告 {len(missing):,} 个[未解析符号](missing-symbols.txt)，详见[链接器日志](link.log)。",
                file=out,
            )
        print('\n## 启动路径和抽查方法\n', file=out)
        print('| 方法 | RVA | 结果 | 首个诊断 |', file=out)
        print('|---|---|---|---|', file=out)
        for label in labels:
            if label in named:
                row = named[label]
                msg = row['diagnostic'].replace('|', '\\|')
                print(f"| \u0060{label}\u0060 | {row['RVA']} | {row['status']} | {msg} |", file=out)
        print(
            '\n查看[逐方法结果](methods.tsv)、[逐地址结果](results.tsv)和[外部符号清单](undefined.txt)。',
            file=out,
        )
    print('Dumper address coverage:', len(listed), dict(counts))


if __name__ == '__main__':
    main()
