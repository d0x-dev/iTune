import json

# Read catalog
with open('C:/iTune/app/src/main/assets/modules/store_catalog.json', 'r', encoding='utf-8') as f:
    data = json.load(f)

# Modules to remove (incompatible .mochypck format)
modules_to_remove = {'tastefm', 'navichy_source', 'navidrome_total', 'soundcloud_pack', 'keqing_youtube', 'serein_ephemera'}

# Filter modules
original_count = len(data['modules'])
data['modules'] = [m for m in data['modules'] if m.get('id', '') not in modules_to_remove]
removed_count = original_count - len(data['modules'])

# Filter collections
if 'collections' in data:
    for key in data['collections']:
        data['collections'][key] = [m for m in data['collections'][key] if m not in modules_to_remove]

# Write back
with open('C:/iTune/app/src/main/assets/modules/store_catalog.json', 'w', encoding='utf-8') as f:
    json.dump(data, f, indent=2, ensure_ascii=False)

print(f"SUCCESS: Removed {removed_count} incompatible modules")
print(f"Remaining: {len(data['modules'])} modules")
print(f"Collections keys: {list(data.get('collections', {}).keys())}")