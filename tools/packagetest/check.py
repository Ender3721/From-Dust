from pathlib import Path
from zipfile import ZipFile
import json,collections,hashlib,tomllib
props=dict(row.split('=',1) for row in Path('gradle.properties').read_text(encoding='utf8').splitlines() if '=' in row)
version=props['mod_version']
jar=Path(f'build/libs/mcmod-{version}.jar')
def unique(items):
    assert len(dict(items))==len(items),'duplicate key'
    return dict(items)
with ZipFile(jar) as z:
    assert z.testzip()==None and len(set(z.namelist()))==len(z.namelist())
    names=[n for n in z.namelist() if not n.endswith('/')]
    assert not any(k in n for n in names for k in ['SurvivalRun','probe','Visit','Playtest','Showcase','Trailhead','Arena.class','Wild.class','RouteTest','dust_verifier','options.txt','saves/','.java','local.properties'])
    metadata=tomllib.loads(z.read('META-INF/neoforge.mods.toml').decode('utf8'))
    mod,=metadata['mods']
    assert mod['modId']==props['mod_id'] and mod['version']==version
    assert mod['authors']==props['mod_authors'] and mod['authors'].strip()
    assert ('Required Notice: Copyright (c) 2026 '+mod['authors']).encode('utf8') in z.read('META-INF/NOTICE.txt')
    assert metadata['license']==props['mod_license']=='PolyForm-Noncommercial-1.0.0'
    for filename in ['LICENSE','NOTICE.txt','TEMPLATE_LICENSE.txt']:
        assert z.read('META-INF/'+filename)==Path(filename).read_bytes()
    print('Metadata verified',mod['version'],mod['authors'],metadata['license'])
    jsons={n:json.loads(z.read(n),object_pairs_hook=unique) for n in names if n.endswith('.json')}
    zh=jsons['assets/mcmod/lang/zh_cn.json']
    en=jsons['assets/mcmod/lang/en_us.json']
    assert set(zh)==set(en)
    assert 'dev/ender3721/mcmod/MeridianMusic.class' in names
    events=jsons['assets/mcmod/sounds.json']
    for cue in ['prepare','battle','finale']:
        event=events['music.meridian.'+cue]
        assert event['replace'] and len(event['sounds'])==1
        entry=event['sounds'][0]
        assert entry['name']=='mcmod:music/meridian/'+cue and entry['stream']
        assert 0<entry['volume']<=1
        path='assets/mcmod/sounds/music/meridian/'+cue+'.ogg'
        recording=z.read(path)
        assert recording==(Path('src/main/resources')/path).read_bytes()
        assert recording.startswith(b'OggS') and b'\x01vorbis' in recording[:128]
    print('Meridian score verified',3,'streamed Ogg Vorbis tracks')
    print('languages',len(zh),len(en),'json',len(jsons))
    for path,count in [('data/mcmod/advancement/',30),('data/mcmod/recipe/',45),('assets/mcmod/blockstates/',15),('assets/mcmod/models/item/',97)]:
        actual=len([n for n in names if n.startswith(path)])
        print(path,actual)
        assert actual==count
    mixins=jsons['mcmod.mixins.json']
    assert b'config="mcmod.mixins.json"' in z.read('META-INF/neoforge.mods.toml')
    for cls in mixins['mixins']+mixins.get('client',[]):
        assert mixins['package'].replace('.','/')+'/'+cls+'.class' in names
    for n,d in jsons.items():
        if n.startswith('data/mcmod/recipe/'):
            assert d['type'] in ('minecraft:crafting_shaped','mcmod:upgrade_pack','minecraft:crafting_shapeless'), d['type']
        if n.startswith('data/mcmod/advancement/recipes/'):
            for recipe in d['rewards']['recipes']:
                assert 'data/mcmod/recipe/'+recipe.split(':')[1]+'.json' in jsons
            continue
        if n.startswith('data/mcmod/advancement/'):
            if 'parent' in d:
                assert 'data/mcmod/advancement/'+d['parent'].split(':')[-1]+'.json' in jsons
            assert d['display']['description']['translate'] in zh and d['display']['title']['translate'] in zh
        if n.startswith('assets/mcmod/models/'):
            for texture in d.get('textures',{}).values():
                if texture.startswith('mcmod:'):
                    assert 'assets/mcmod/textures/'+texture.split(':')[1]+'.png' in names
            if d.get('parent','').startswith('mcmod:'):
                assert 'assets/mcmod/models/'+d['parent'].split(':')[1]+'.json' in names
    assert 'data/mcmod/dimension/domain.json' in jsons and 'data/mcmod/dimension_type/domain.json' in jsons
    entries=jsons['data/neoforge/loot_modifiers/global_loot_modifiers.json']
    assert not entries['replace'] and entries['entries'].count('mcmod:chest_bottles')==1
    loot=jsons['data/mcmod/loot_modifiers/chest_bottles.json']
    assert loot['type']=='mcmod:chest_bottles' and loot['small_per_10000']==1250 and loot['medium_per_10000']==50
    assert 'itemGroup.mcmod.workshop' in zh and 'mcmod.bottle.use' in zh
    for size in ['small','medium','large']:
        name=size+'_dust_bottle'
        assert 'item.mcmod.'+name in zh
        assert jsons['assets/mcmod/models/item/'+name+'.json']['textures']['layer0']=='mcmod:item/'+name
        png='assets/mcmod/textures/item/'+name+'.png'
        blob=z.read(png)
        assert int.from_bytes(blob[16:20],'big')==32
        assert int.from_bytes(blob[20:24],'big')==(512 if size=='large' else 32)
        if size=='large':
            assert json.loads(z.read(png+'.mcmeta'))['animation']['frametime']==3
        assert all(name not in json.dumps(v) for k,v in jsons.items() if k.startswith('data/mcmod/recipe/'))
    extras=['WavesCheck','TrialCraftCheck','OutcomeCheck','BenefitsCheck','CreativeCheck','ChestCheck','CollisionCheck','FinalGearCheck','ExportCheck','RefinementCheck','TrialCheck','LedgerCheck','FinaleCheck','ScoreCheck','DomainCheck','MeridianMap']
    assert not any(k in n for k in extras for n in names)
    for prod in ['TrialHunter','TrialMinion','DomainEntry','DomainMove','client/DomainEntryRenderer']:
        assert 'dev/ender3721/mcmod/'+prod+'.class' in names
    for prod in ['TrialWaves','ClockSwarm','ClockEcho','client/ClockRenderer','client/ClockEchoRenderer','DustBottle','ChestBottles','WorkshopTab','TrialReturns','FinalEnchantments','SummoningCore','client/AttuneScreen','FinalBoss','FinalTrial','DustLedger','Reforging','IncrementForge','client/FinalBossRenderer','client/ForgeScreen']:
        assert 'dev/ender3721/mcmod/'+prod+'.class' in names
    assert jsons['data/mcmod/damage_type/clock_strike.json']['scaling']=='never'
    for tag in ('armor','shield','cooldown','resistance','enchantments'):
        assert jsons['data/minecraft/tags/damage_type/bypasses_'+tag+'.json']=={'replace':False,'values':['mcmod:clock_strike']}
    for lang in (zh,en):
        for key in ('entity.mcmod.clock_echo','entity.mcmod.trial_hunter','entity.mcmod.clock_shard',
                    'mcmod.trial.pack','mcmod.trial.claim_inventory','mcmod.domain.sweep','mcmod.domain.solo'):
            assert key in lang
        assert lang['mcmod.trial.inventory']!=lang['mcmod.trial.claim_inventory']
        assert all('mcmod.trial.outcome.spell.'+str(i) in lang for i in range(1,5))
    gear=set()
    for kind in ['swords','axes','pickaxes','shovels','hoes','head_armor','chest_armor','leg_armor','foot_armor']:
        tag=jsons['data/minecraft/tags/item/'+kind+'.json']
        assert not tag.get('replace',False) and len(tag['values'])==4
        for item in tag['values']:
            assert item.startswith('mcmod:') and item not in gear
            assert 'assets/mcmod/models/item/'+item.split(':')[1]+'.json' in jsons
            gear.add(item)
    assert len(gear)==36 and 'data/mcmod/loot_table/blocks/increment_forge.json' in jsons
    def recipe(name):
        return jsons['data/mcmod/recipe/'+name+'.json']
    for prev,name,mat in [('increment_pack','infinite_pack','increment_ii'),('infinite_pack','advanced_pack','increment_iii'),('advanced_pack','final_pack','final_ingot')]:
        rec=recipe(name)
        assert rec['type']=='mcmod:upgrade_pack' and rec['pattern']==['III','ICI','III']
        assert rec['key']=={'C':{'item':'mcmod:'+prev},'I':{'item':'mcmod:'+mat}} and rec['result']['id']=='mcmod:'+name
    assert recipe('increment_block_iii')['pattern']==['III']*3
    assert recipe('unpack_increment_iii')['result']=={'id':'mcmod:increment_iii','count':9}
    assert recipe('summoning_core')['pattern']==['BBB','BDB','BBB']
    assert recipe('summoning_core')['key']=={'B':{'item':'mcmod:increment_block_iii'},'D':{'item':'mcmod:increment_domain'}}
    for name in gear:
        if name.startswith('mcmod:final_'):
            assert recipe(name[6:])['key']['I']['item']=='mcmod:final_ingot'
            assert 'item.mcmod.'+name[6:] in zh
    assert '普通' not in zh['mcmod.pack.recipe.2'] and '无限堆叠' in zh['mcmod.pack.recipe.2']
    assert 'data/mcmod/advancement/finale.json' in jsons
    assert 'data/mcmod/recipe/increment_domain.json' in jsons
    assert 'data/mcmod/recipe/domain_seal.json' in jsons
    assert 'assets/mcmod/textures/entity/lord.png' in names
    assert jsons['data/mcmod/tags/worldgen/structure/desert_temples.json']['values']==["minecraft:desert_pyramid"]
    assert all(f'mcmod.explore.step.{i}' in zh for i in range(6))
    assert 'mcmod.mode.overflow' not in zh and 'mcmod.status.blocked' not in zh
    assert jsons['data/mcmod/recipe/domain_seal.json']['result']['id']=='mcmod:domain_seal'
    assert not any(k in n for n in names for k in ['ServerChecks','SurveyCheck','StrikeCheck','AbilityCheck','structure/empty.nbt','SuppliesCheck','PortalCheck','PowerCheck','TuningCheck','LordCheck','PersonalCheck','DomainCheck','SurvivalRun','DustVerifier','CutVertices','LevelRendererMixin','.properties.backup'])
    for t in ('i','ii','iii'):
        png='assets/mcmod/textures/item/increment_'+t+'.png'
        content=z.read(png)
        assert int.from_bytes(content[16:20],'big')==32
        assert int.from_bytes(content[20:24],'big')==(1024 if t=='iii' else 32)
    assert json.loads(z.read(png+'.mcmeta'))["animation"]==dict(frametime=2, interpolate=True)
    print('JAR verified',len(names),'files',hashlib.sha256(jar.read_bytes()).hexdigest())
