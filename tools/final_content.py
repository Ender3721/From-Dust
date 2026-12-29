"""Rebuild the original pedestal geometry, unlocks and final-tier recipes."""
from pathlib import Path
import json
root=Path(__file__).resolve().parent.parent/'src/main/resources'
assets=root/'assets/mcmod'
data=root/'data/mcmod'
recipes=data/'recipe'
def write(f,obj):
    f.parent.mkdir(exist_ok=True,parents=True)
    f.write_text(json.dumps(obj,indent=2,ensure_ascii=False)+'\n','utf8')
def item(i):
    return {'item':'mcmod:'+i}
def output(i,n=1):
    return {'id':'mcmod:'+i,'count':n}
def pattern(name,shape,keys,category='equipment'):
    write(recipes/(name+'.json'),{'type':'minecraft:crafting_shaped','category':category,'pattern':shape,
        'key':{k:item(v) for k,v in keys.items()},'result':output(name)})
def unlock(name,source,results):
    cond={'trigger':'minecraft:inventory_changed','conditions':{'items':[{'items':'mcmod:'+source}]}}
    write(data/'advancement/recipes'/(name+'.json'),{'criteria':{'acquired':cond},'rewards':{'recipes':['mcmod:'+n for n in results]}})
def block(id):
    m='mcmod:block/'+id
    write(assets/'blockstates'/(id+'.json'),{'variants':{'':{'model':m}}})
    write(assets/'models/item'/(id+'.json'),{'parent':m})
    loot=json.loads((data/'loot_table/blocks/increment_forge.json').read_text('utf8').replace('mcmod:increment_forge','mcmod:'+id))
    write(data/'loot_table/blocks'/(id+'.json'),loot)
def cube(a,b,t,rot=None,light=0):
    c={'from':a,'to':b,'faces':{f:{'uv':[0,0,16,16],'texture':'#'+t} for f in ('up','down','north','east','south','west')}}
    if rot:c['rotation']={'axis':rot[0],'angle':rot[1],'origin':[8,10,8]}
    if light:c['light_emission']=light
    return c
metal='increment_block_iii'
core='summoning_core'
for id in [metal,core]:block(id)
write(assets/'models/block'/f'{metal}.json',{'parent':'minecraft:block/cube_all','textures':{'all':'mcmod:block/'+metal}})
elements=[cube([1,0,1],[15,2,15],'pad'),cube([2,2,2],[14,3,14],'metal'),
          cube([3,3,3],[13,4,13],'pad'),cube([4.5,6.5,4.5],[11.5,13.5,11.5],'crystal',('z',45),12)]
for x in [1,12]:
    for z in [1,12]:
        elements += [cube([x,2,z],[x+3,6,z+3],'gold'),cube([x+.5,6,z+.5],[x+2.5,7,z+2.5],'crystal',light=10)]
for y in [4,14]:
    elements.append(cube([6.5,y,6.5],[9.5,y+1.5,9.5],'gold',('y',45)))
for x in [1.5,13]:
    elements.append(cube([x,7,7],[x+1.5,12,9],'gold'))
tex={'pad':'mcmod:block/summon_pad','metal':'mcmod:block/'+metal,'gold':'mcmod:block/summon_gold',
    'crystal':'mcmod:block/summon_crystal','particle':'mcmod:block/summon_crystal'}
write(assets/'models/block'/f'{core}.json',{'parent':'minecraft:block/block','ambientocclusion':False,'textures':tex,'elements':elements})
pattern(metal,['III']*3,{'I':'increment_iii'},'building')
write(recipes/'unpack_increment_iii.json',{'type':'minecraft:crafting_shapeless','category':'misc',
    'ingredients':[item(metal)],'result':output('increment_iii',9)})
pattern(core,['BBB','BDB','BBB'],{'B':metal,'D':'increment_domain'})
unlock(metal,'increment_iii',[metal])
unlock(core,metal,[core,'unpack_increment_iii'])
pieces=['sword','pickaxe','axe','shovel','hoe','helmet','chestplate','leggings','boots']
for name in pieces+['ingot','pack']:
    key='final_'+name
    path='increment_'+name+'_iii'
    if name in pieces:
        src=(recipes/f'{path}.json').read_text('utf8')
        write(recipes/f'{key}.json',json.loads(src.replace('mcmod:'+path,'mcmod:'+key).replace('mcmod:increment_iii','mcmod:final_ingot')))
    parent='handheld' if name in pieces[:5] else 'generated'
    write(assets/'models/item'/f'{key}.json',{'parent':'minecraft:item/'+parent,'textures':{'layer0':'mcmod:item/'+key}})
for tag in (root/'data/minecraft/tags/item').glob('*.json'):
    obj=json.loads(tag.read_text('utf8'))
    for name in pieces:
        if 'mcmod:increment_'+name+'_iii' in obj['values'] and 'mcmod:final_'+name not in obj['values']:
            obj['values'].append('mcmod:final_'+name)
            write(tag,obj)
pack=json.loads((recipes/'advanced_pack.json').read_text('utf8'))
assert pack['key']['C']==item('infinite_pack')
pack['key']['C']=item('advanced_pack')
pack['key']['I']=item('final_ingot')
pack['result']=output('final_pack')
write(recipes/'final_pack.json',pack)
unlock('final_ingot','final_ingot',['final_'+n for n in pieces+['pack']])
