import json, re
f='/home/user/arc-raiders-stash-optimizer/app/src/main/java/app/stashopt/ui/BenchIcons.kt'
s=open(f).read()
P=json.load(open('paths.json'))
names={'scrappy':'SCRAPPY','workbench':'WORKBENCH','equipment_bench':'GEAR_BENCH','weapon_bench':'GUNSMITH','explosives_bench':'EXPLOSIVES','utility_bench':'UTILITY','refiner':'REFINER','med_station':'MEDICAL','research_station':'RESEARCH'}
def lit(d):
    d=re.sub(r'\s+',' ',d); ch=[d[i:i+150] for i in range(0,len(d),150)]
    return ' +\n    '.join(f'"{c}"' for c in ch)
body=''.join(f'private val {v} = glyph("{k}",\n    {lit(P[k])})\n' for k,v in names.items())
doc='''/**
 * Workshop station icons, redrawn in 2.2 to match the game's workshop rail
 * (docs/reference/ingame-station-icons.png) with hard edges. Each glyph is built from exact shapes
 * (rectangles, discs, ellipses, rotated bars and straight-edged polygons) whose sizes were fitted
 * to a 16x upscale of the in-game chip, instead of tracing its blurry outline, so straight edges stay
 * straight and corners stay sharp. The viewport is the whole chip: 24 units = the circle's diameter.
 * Subpaths may overlap: they are filled non-zero, with holes wound the other way.
 */
private fun glyph(name: String, d: String): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
    .addPath(addPathNodes(d), pathFillType = PathFillType.NonZero, fill = SolidColor(Color.White)).build()

'''
a=s.index('/**\n * Workshop station icons'); b=s.index('private val FALLBACK_GLYPH')
s=s[:a]+doc+body+s[b:]
open(f,'w').write(s)
