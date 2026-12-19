import math
from pathlib import Path
import bpy

# Resolve output path relative to the repo root (tools/build_pen_glb.py -> repo root)
REPO_ROOT = Path(__file__).resolve().parent.parent
OUTPUT_GLB = REPO_ROOT / "app" / "src" / "main" / "assets" / "pen_exploded.glb"
OUTPUT_GLB.parent.mkdir(parents=True, exist_ok=True)

bpy.ops.wm.read_factory_settings(use_empty=True)

scene = bpy.context.scene
scene.unit_settings.system = 'METRIC'
scene.unit_settings.scale_length = 1.0


def make_pbr_material(
    name: str,
    base_color=(0.8, 0.8, 0.8, 1.0),
    metallic: float = 0.0,
    roughness: float = 0.4,
    clearcoat: float = 0.0,
):
    mat = bpy.data.materials.new(name=name)
    mat.use_nodes = True
    bsdf = mat.node_tree.nodes.get("Principled BSDF")
    bsdf.inputs["Base Color"].default_value = base_color
    bsdf.inputs["Metallic"].default_value = metallic
    bsdf.inputs["Roughness"].default_value = roughness
    if "Coat Weight" in bsdf.inputs:
        bsdf.inputs["Coat Weight"].default_value = clearcoat
    return mat


def link_obj(obj, parent=None):
    if obj.name not in scene.collection.objects:
        scene.collection.objects.link(obj)
    if parent is not None:
        obj.parent = parent
    return obj


# Root along X axis (clicker left, tip right)
root = bpy.data.objects.new("PenRoot", None)
link_obj(root)

mat_paper = make_pbr_material("Mat_Paper", (0.91, 0.89, 0.84, 1.0), metallic=0.05, roughness=0.32, clearcoat=0.25)
mat_orange = make_pbr_material("Mat_Orange", (0.93, 0.36, 0.11, 1.0), metallic=0.10, roughness=0.28, clearcoat=0.40)
mat_steel = make_pbr_material("Mat_Steel", (0.76, 0.78, 0.81, 1.0), metallic=0.96, roughness=0.22)
mat_carbide = make_pbr_material("Mat_Carbide", (0.18, 0.19, 0.21, 1.0), metallic=0.92, roughness=0.14)

# 1. CLICKER (x: -0.068 .. -0.054)
bpy.ops.mesh.primitive_cylinder_add(vertices=32, radius=0.0048, depth=0.014, location=(-0.061, 0.0, 0.0))
clicker = bpy.context.active_object
clicker.name = "Clicker"
clicker.rotation_euler = (0.0, math.radians(90.0), 0.0)
clicker.data.materials.append(mat_orange)
link_obj(clicker, root)

# 2. BARREL (open-ended sleeve, x: -0.054 .. +0.026)
bpy.ops.mesh.primitive_cylinder_add(vertices=48, radius=0.0072, depth=0.080, location=(-0.014, 0.0, 0.0))
barrel = bpy.context.active_object
barrel.name = "Barrel"
barrel.rotation_euler = (0.0, math.radians(90.0), 0.0)
solid = barrel.modifiers.new("Solidify", type='SOLIDIFY')
solid.thickness = 0.0012
solid.offset = -1.0
barrel.data.materials.append(mat_paper)
link_obj(barrel, root)

# 3. SPRING (helical coil, x: -0.040 .. 0.000)
curve_data = bpy.data.curves.new("SpringCurve", type='CURVE')
curve_data.dimensions = '3D'
curve_data.bevel_depth = 0.00085
curve_data.bevel_resolution = 8
spline = curve_data.splines.new('POLY')
turns = 11
steps = turns * 14
pts = []
for i in range(steps + 1):
    t = i / steps
    x = -0.040 + t * 0.040
    ang = t * turns * 2.0 * math.pi
    r = 0.0043
    pts.append((x, math.cos(ang) * r, math.sin(ang) * r, 1.0))
spline.points.add(len(pts) - 1)
for idx, p in enumerate(pts):
    spline.points[idx].co = p
spring = bpy.data.objects.new("Spring", curve_data)
spring.data.materials.append(mat_steel)
link_obj(spring, root)

# 4. REFILL (ink tube + nib, x: -0.014 .. +0.078)
bpy.ops.mesh.primitive_cylinder_add(vertices=28, radius=0.0024, depth=0.084, location=(0.028, 0.0, 0.0))
refill = bpy.context.active_object
refill.name = "Refill"
refill.rotation_euler = (0.0, math.radians(90.0), 0.0)
refill.data.materials.append(mat_orange)
link_obj(refill, root)

bpy.ops.mesh.primitive_cone_add(vertices=24, radius1=0.0024, radius2=0.0006, depth=0.010, location=(0.075, 0.0, 0.0))
nib = bpy.context.active_object
nib.name = "RefillNib"
nib.rotation_euler = (0.0, math.radians(90.0), 0.0)
nib.data.materials.append(mat_carbide)
link_obj(nib, root)

# 5. CONE AND TIP (tapered nose cone, x: +0.026 .. +0.086)
bpy.ops.mesh.primitive_cone_add(vertices=48, radius1=0.0072, radius2=0.0018, depth=0.060, location=(0.056, 0.0, 0.0))
cone = bpy.context.active_object
cone.name = "ConeAndTip"
cone.rotation_euler = (0.0, math.radians(-90.0), 0.0)
cone.data.materials.append(mat_paper)
link_obj(cone, root)

bpy.ops.object.select_all(action='DESELECT')
for obj in (root, clicker, barrel, spring, refill, nib, cone):
    obj.select_set(True)
scene.view_layers[0].objects.active = root

bpy.ops.export_scene.gltf(
    filepath=str(OUTPUT_GLB),
    export_format='GLB',
    use_selection=True,
    export_apply=False,
    export_yup=True,
)
print(f"Exported {OUTPUT_GLB} ({OUTPUT_GLB.stat().st_size} bytes)")
