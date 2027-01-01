#!/usr/bin/env python3
"""Prepares the wiki in docs/ from the files of the mod: names and recipes, and pictures of items.
Every block and item has a page of its own in docs/uk/items and docs/en/items; its description says what it is for.
Every program has one in docs/uk/programs and docs/en/programs, which names the floppies it is on.

    python3 tools/wiki.py            names and recipes; run it after changing either
    python3 tools/wiki.py --icons    pictures too, after ./gradlew :mod:runDemo -Pdemo=icons on a screen of 1920x1440; needs Pillow
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MOD = ROOT / 'mod/src/main/resources'
DOCS = ROOT / 'docs'
DEMO = ROOT / 'mod/run/demo'

# What stands for a tag in a recipe: icon, English, Ukrainian.
OTHERS = {
    'iron_ingot': ('Iron ingot', 'Залізний злиток'), 'iron_nugget': ('Iron nugget', 'Залізний самородок'),
    'copper_ingot': ('Copper ingot', 'Мідний злиток'), 'gold_nugget': ('Gold nugget', 'Золотий самородок'), 'gold_ingot': ('Gold ingot', 'Золотий злиток'),
    'redstone': ('Redstone dust', 'Редстоуновий пил'), 'quartz': ('Nether quartz', 'Незерський кварц'),
    'diamond': ('Diamond', 'Діамант'), 'glowstone_dust': ('Glowstone dust', 'Світлопил'),
    'iron_bars': ('Iron bars', 'Залізні ґрати'), 'glass_pane': ('Any glass pane', 'Будь-яка скляна панель'), 'redstone_block': ('Block of redstone', 'Блок редстоуну'),
    'iron_block': ('Block of iron', 'Блок заліза'), 'copper_block': ('Block of copper', 'Блок міді'),
    'comparator': ('Redstone comparator', 'Редстоуновий компаратор'), 'note_block': ('Note block', 'Нотний блок'),
    'piston': ('Piston', 'Поршень'), 'stone_button': ('Stone button', "Кам'яна кнопка"), 'paper': ('Paper', 'Папір'),
    'book': ('Book', 'Книга'), 'dried_kelp': ('Dried kelp', 'Сушена ламінарія'), 'sugar': ('Sugar', 'Цукор'),
    'string': ('String', 'Нитка'), 'stick': ('Stick', 'Палиця'), 'brick': ('Brick', 'Цеглина'), 'oak_log': ('Any log', 'Будь-яка колода'),
    'oak_planks': ('Any planks', 'Будь-які дошки'), 'emerald': ('Emerald', 'Смарагд'),
    'yellow_dye': ('Yellow dye', 'Жовтий барвник'), 'black_dye': ('Black dye', 'Чорний барвник'), 'blue_dye': ('Blue dye', 'Синій барвник'),
    'green_dye': ('Green dye', 'Зелений барвник'), 'lime_dye': ('Lime dye', 'Лаймовий барвник'),
    'gray_dye': ('Gray dye', 'Сірий барвник'), 'white_dye': ('White dye', 'Білий барвник'), 'red_dye': ('Red dye', 'Червоний барвник'),
    'amethyst_shard': ('Amethyst shard', 'Аметистовий уламок'), 'chest': ('Chest', 'Скриня'), 'leather': ('Leather', 'Шкіра'),
    'lightning_rod': ('Lightning rod', 'Громовідвід'), 'red_stained_glass_pane': ('Red stained glass pane', 'Червона скляна панель'),
}
TAGS = {
    'c:ingots/iron': 'iron_ingot', 'c:ingots/copper': 'copper_ingot', 'c:nuggets/iron': 'iron_nugget', 'c:nuggets/gold': 'gold_nugget', 'c:ingots/gold': 'gold_ingot',
    'c:dusts/redstone': 'redstone', 'c:dusts/glowstone': 'glowstone_dust', 'c:gems/quartz': 'quartz', 'c:gems/diamond': 'diamond',
    'c:gems/amethyst': 'amethyst_shard',
    'c:strings': 'string', 'c:slime_balls': 'slime_ball', 'c:glass_panes': 'glass_pane', 'c:storage_blocks/redstone': 'redstone_block', 'minecraft:logs': 'oak_log',
    'minecraft:planks': 'oak_planks', 'minecraft:buttons': 'stone_button',
}
GROUPS = [
    ('computer', 'Computer', "Комп'ютер", '''screwdriver pc_case_xt motherboard_xt cpu_8086 bios_chip ram_64k ram_256k psu_xt_63w psu_xt_130w
        card_mda card_cga card_floppy_xt floppy_drive_360k card_mfm_xt hard_drive_mfm_20mb case_fan ups monitor_mono monitor_color keyboard_xt'''),
    ('at', '286 computer', "Комп'ютер 286", '''pc_case_at motherboard_286 cpu_286 ram_sipp_256k ram_sipp_1mb psu_at_200w card_ega card_disk_at card_serial_at
        floppy_drive_1200k floppy_drive_720k hard_drive_mfm_40mb monitor_ega keyboard_at mouse_serial'''),
    ('386', '386 computer', "Комп'ютер 386", '''pc_case_tower motherboard_386 cpu_386 ram_simm_1mb ram_simm_4mb psu_at_250w card_vga card_ide
        floppy_drive_1440k hard_drive_ide_100mb monitor_vga keyboard_ps2 mouse_ps2'''),
    ('server', 'Server', 'Сервер', 'server_tower server_rack card_scsi hard_drive_scsi_300mb psu_server tape_drive_scsi tape_cassette serial_terminal kvm_switch kvm_cable ender_archive'),
    ('tv', 'Televisions', 'Телевізори', 'tv_color tv_wooden tv_remote av_cable'),
    ('console', 'Game console', 'Ігрова приставка', 'console_8bit console_gamepad tv_antenna_cable cartridge_snake cartridge_tennis cartridge_bricks cartridge_dev mcu_programmer eprom_blank cartridge_blank uv_eraser eprom_written cartridge_written console_handheld console_handheld_color link_cable pocket_cartridge_snake pocket_cartridge_tennis pocket_cartridge_mines pocket_cartridge_blank pocket_cartridge_written'),
    ('sound', 'Sound', 'Звук', 'card_sound speakers audio_cable audio_rca_cable'),
    ('ports', 'Ports, cables, printer', 'Порти, кабелі, принтер', '''video_cable vga_cable card_serial serial_cable adapter_db25_de9 card_multi_serial serial_rj45_cable card_parallel parallel_cable
        printer_dot_matrix printer_paper printer_ribbon_color label_blank label_printed card_ne1000 network_coax_cable bnc_tee bnc_terminator card_ne2000 network_utp_cable network_hub network_switch card_wavelan'''),
    ('software', 'Floppies', 'Дискети', 'floppy_360k_blank floppy_1200k_blank floppy_720k_blank floppy_1440k_blank software_counter floppy_360k_freedos floppy_720k_freedos memory_card_freedos'),
    ('radio', 'Radio', 'Радіо', '''radio_modem coax_cable mast_section antenna_whip antenna_yagi antenna_wire walkie_cb walkie_vhf walkie_uhf
        phone_charger radio_base_station repeater spectrum_analyzer jammer'''),
    ('phones', 'Telephones', 'Телефони', '''phone_exchange exchange_battery phone_cable phone_rotary phone_desk phone_wall payphone phone_modem
        phone_pole phone_pole_top phone_junction_box phone_distribution_box phone_cable_multi trunk_cable'''),
    ('mobile', 'Mobile network', 'Мобільна мережа', '''msc_rack hlr_rack bts_cabinet bts_carrier_module cell_antenna_omni cell_antenna_sector
        mast_light microwave_dish battery_cabinet sim_card phone_bag phone_brick phone_compact phone_flip phone_gsm_candybar phone_gsm_brick pager phone_data_cable palmtop_dos memory_card_512k memory_card_1mb card_memory_reader portable_floppy_drive'''),
]


# Bought, or made by a machine
NO_RECIPE = 'label_printed pocket_cartridge_snake pocket_cartridge_tennis pocket_cartridge_mines pocket_cartridge_written cartridge_snake cartridge_tennis cartridge_bricks cartridge_written eprom_written'.split()


def ingredient(entry):
    if isinstance(entry, list):  # one of them
        return ingredient(entry[0])
    if 'tag' in entry:
        tag = entry['tag']
        return tag.split('/')[1] + '_dye' if tag.startswith('c:dyes/') else TAGS[tag]
    return entry['item'].split(':')[1]


def write(name, data):
    path = DOCS / '_data' / name
    path.write_text(json.dumps(data, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')


def recipes():
    names = {lang: json.loads((MOD / f'assets/tactcraft/lang/{file}.json').read_text(encoding='utf-8'))
             for lang, file in (('en', 'en_us'), ('uk', 'uk_ua'))}
    items = {name: {'en': en, 'uk': uk} for name, (en, uk) in OTHERS.items()}
    for key, en in names['en'].items():
        kind, *rest = key.split('.')
        if kind in ('item', 'block') and len(rest) == 2:
            items[rest[1]] = {'en': en, 'uk': names['uk'][key], 'own': True}
            if rest[1] in ('memory_card_pocket', 'memory_card_freedos') or rest[1].startswith('floppy_') and 'drive_' not in rest[1] and not rest[1].endswith('blank'):
                items[rest[1]]['software'] = True  # bought, and described with the programs

    found = {}
    for path in sorted((MOD / 'data/tactcraft/recipe').glob('*.json')):
        recipe = json.loads(path.read_text(encoding='utf-8'))
        if recipe['type'].startswith('tactcraft:') and 'ingredients' not in recipe:
            continue  # described on the pages
        grid = [''] * 9
        if 'pattern' in recipe:
            keys = {k: ingredient(v) for k, v in recipe['key'].items()}
            for y, row in enumerate(recipe['pattern']):
                for x, c in enumerate(row):
                    grid[y * 3 + x] = keys.get(c, '')
        else:
            for i, entry in enumerate(recipe['ingredients']):
                grid[i] = ingredient(entry)
        found[path.stem] = {'id': path.stem, 'count': recipe['result'].get('count', 1), 'grid': grid,
                            'optional': 'neoforge:conditions' in recipe, 'shapeless': 'pattern' not in recipe}
    groups = [{'id': gid, 'en': en, 'uk': uk, 'recipes': [found.pop(name) for name in ids.split() if name not in NO_RECIPE]} for gid, en, uk, ids in GROUPS]
    if found:
        sys.exit('Put these into a group: ' + ' '.join(found))
    write('items.json', dict(sorted(items.items())))
    write('recipes.json', groups)
    things(items)
    programs(items)
    missing = [name for name in items if not (DOCS / f'images/items/{name}.png').exists()]
    if missing and '--icons' not in sys.argv:
        print('No picture yet:', *missing)


def purpose(name, lang, kind='items'):
    path = DOCS / lang / kind / f'{name}.md'
    if not path.exists():
        sys.exit(f'Write a page: {path.relative_to(ROOT)}')
    return json.loads(next(line for line in path.read_text(encoding='utf-8').splitlines() if line.startswith('description: '))[13:])


def things(items):
    groups = [{'id': gid, 'en': en, 'uk': uk, 'things': [{'id': name, 'en': purpose(name, 'en'), 'uk': purpose(name, 'uk')}
              for name in ids.replace('printer_paper', 'printer_paper printout').split() if 'software' not in items[name]]} for gid, en, uk, ids in GROUPS]
    listed = {thing['id'] for group in groups for thing in group['things']}
    left = [name for name, item in items.items() if 'own' in item and 'software' not in item and name not in listed]
    if left:
        sys.exit('Put these into a group: ' + ' '.join(left))
    write('things.json', groups)


# In the order of the list; the names of the pages. What is not here is missing in the wiki.
PROGRAMS = '''freedos term xfer diskcopy edit oc vikna pocket_vikna datebook phones mouse notepad paint calc clock cards mines workgrp
    pbx comm remote bbs msc hlr net ping share ftp chat mozaika websrv route tracert gate novakserver novak login mail talk capture drvlink carddrv battery play basic build repo game gbasic tiles tunes asm65 try burn label'''.split()
FLOPPIES = 'freedos office otaman vikna2 vikna3 pocket fun workgroups pbx comm bbs operator net novakdos novak drives sound dev gamedev'.split()


def programs(items):
    """Floppy by floppy, with who sells it, from the list of the villagers."""
    source = (ROOT / 'mod/src/main/java/tactcraft/mod/software/Product.java').read_text(encoding='utf-8')
    firms = {'MIDSOFT': 'MidSoft', 'OTAMAN': 'Otaman Computing', 'BORSHLAND': 'Borshland', 'DZVIN': 'Dzvin Systems', 'HAYLOFT': 'Hayloft', 'SOTA': 'Sota Telecom', 'NOVAK': 'Novak', 'BLINCHYK': 'Blinchyk Labs', 'PIXELON': 'Pixelon'}
    sold = {name.lower(): (firms.get(firm[5:]), int(level), int(price)) for name, firm, level, price in
            re.findall(r'new Product\(Registry\.(?:FLOPPY|MEMORY_CARD)_(\w+), ([\w.]+), (\d+), (\d+)\)', source) if not name.endswith('_720K')}
    if set(sold) != set(FLOPPIES):
        sys.exit('Compare FLOPPIES with Product.java')
    for lang in ('en', 'uk'):
        pages = {path.stem for path in (DOCS / lang / 'programs').glob('*.md')}
        if pages != set(PROGRAMS):
            sys.exit(f'Compare PROGRAMS with docs/{lang}/programs: ' + ' '.join(pages ^ set(PROGRAMS)))

    def front(name, lang):
        text = (DOCS / lang / 'programs' / f'{name}.md').read_text(encoding='utf-8')
        return re.search(r'^floppies: \[(.*)]', text, re.M)[1].split(', '), json.loads(re.search(r'^heading: (.*)', text, re.M)[1])
    floppies = []
    for floppy in FLOPPIES:
        firm, level, price = sold[floppy]
        floppies.append({'id': floppy, 'firm': firm, 'level': level, 'emeralds': price,
                         'sizes': sorted((name for name, item in items.items() if 'software' in item and name.endswith('_' + floppy)),
                                         key=lambda name: name.startswith('floppy_720k')),
                         'programs': [{'id': name, 'name': {lang: front(name, lang)[1] for lang in ('en', 'uk')},
                                       **{lang: purpose(name, lang, 'programs') for lang in ('en', 'uk')}}
                                      for name in PROGRAMS if floppy in front(name, 'en')[0]]})
    write('programs.json', floppies)


def icons():
    from PIL import Image, ImageChops
    columns, *names = (DEMO / 'icons.txt').read_text().split()
    black, white = (Image.open(DEMO / f'screenshots/icons_{c}.png').convert('RGB') for c in ('black', 'white'))
    step, size = 96, 64
    if (len(names) - 1) // int(columns) * step + step > black.height or int(columns) * step > black.width:
        sys.exit('The items do not fit on the screen')
    for i, name in enumerate(names):
        x, y = i % int(columns) * step, i // int(columns) * step
        dark, light = (image.crop((x, y, x + step, y + step)) for image in (black, white))
        alpha = ImageChops.invert(ImageChops.subtract(light, dark).convert('L'))
        # On black every colour is already multiplied by its opacity.
        pixels = [tuple(min(255, c * 255 // a) for c in p) + (a,) if a else (0, 0, 0, 0) for p, a in zip(dark.getdata(), alpha.getdata())]
        icon = Image.new('RGBA', (step, step))
        icon.putdata(pixels)
        # Usually the slot in the middle; moved when a model stands out of it.
        left, top, right, bottom = icon.getbbox()
        side = max(size, right - left, bottom - top)
        middle = (step - side) // 2
        at = [min(max(middle, high - side), low) for low, high in ((left, right), (top, bottom))]
        icon = icon.crop((*at, at[0] + side, at[1] + side))
        icon.save(DOCS / f'images/items/{name}.png', optimize=True)


if '--icons' in sys.argv:
    icons()
recipes()
