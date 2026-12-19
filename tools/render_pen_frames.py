import math
from pathlib import Path
import bpy
from mathutils import Vector

REPO_ROOT = Path(__file__).resolve().parent.parent
INPUT_GLB = REPO_ROOT / "app" / "src" / "main" / "assets" / "pen_exploded.glb"
OUTPUT_DIR = REPO_ROOT / "app" / "src" / "main" / "assets" / "pen_frames"
OUTPUT_DIR.mkdir(parents=True, exist_ok=True)

FRAME_COUNT = 48
RES_X = 760
RES_Y = 500

bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene

# Cycles CPU (100% headless-safe on Ubuntu CI, real raytraced metal/reflections)
scene.render.engine = 'CYCLES'
scene.cycles.device = 'CPU'
scene.cycles.samples = 24
scene.cycles.use_denoising = True
scene.cycles.max_bounces = 6
scene.cycles.diffuse_bounces = 3
scene.cycles.glossy_bounces = 4
scene.cycles.transparent_max_bounces = 4

scene.render.resolution_x = RES_X
scene.render.resolution_y = RES_Y
scene.render.resolution_percentage = 100
scene.render.film_transparent = True
scene.render.image_settings.file_format = 'WEBP'
scene.render.image_settings.color_mode = 'RGBA'
scene.render.image_settings.quality = 82

# Filmic / AgX color management for punchy highlights
scene.view_settings.view_transform = 'AgX' if 'AgX' in [i.identifier for i in scene.view_settings.bl_rna.properties['view_transform'].enum_items] else 'Filmic'
scene.view_settings.look = 'None'
scene.view_settings.exposure = 0.25

# Import the prepared AXIOM ONE pen
bpy.ops.import_scene.gltf(filepath=str(INPUT_GLB))

# Collect parts by name
SPECS = [
    ("push_button",   (-0.046,  0.000,  0.000), 0.24, 22.0, 0.00),
    ("rear_cap",      (-0.026,  0.000,  0.000), 0.16,  0.0, 0.00),
    ("clip_screw",    (-0.012,  0.024,  0.014), 0.30, 40.0, 0.00),
    ("pocket_clip",   (-0.008,  0.015,  0.010), 0.20,  0.0, 0.00),
    ("upper_barrel",  (-0.010,  0.000,  0.000), 0.00,  0.0, 0.00),
    ("lower_grip",    ( 0.016,  0.000,  0.000), 0.08,  0.0, 0.00),
    ("refill",        ( 0.010, -0.016,  0.000), 0.14,  0.0, 0.00),
    ("refill_spring", ( 0.040,  0.000,  0.000), 0.20,  0.0, 0.22),
    ("tip_cone",      ( 0.062,  0.000,  0.000), 0.26,  0.0, 0.00),
]

parts = {}
base_loc = {}
base_rot = {}
base_scale = {}

for obj in bpy.data.objects:
    if obj.type == 'MESH':
        # Ensure smooth shading
        for poly in obj.data.polygons:
            poly.use_smooth = True
        lname = obj.name.lower()
        for key, *_ in SPECS:
            if key in lname:
                parts.setdefault(key, []).append(obj)
                base_loc[obj.name] = obj.location.copy()
                base_rot[obj.name] = obj.rotation_euler.copy()
                base_scale[obj.name] = obj.scale.copy()
                break

# Studio World lighting (soft neutral studio gradient)
world = bpy.data.worlds.new("StudioWorld")
scene.world = world
world.use_nodes = True
wnodes = world.node_tree.nodes
wlinks = world.node_tree.links
wnodes.clear()
bg = wnodes.new("ShaderNodeBackground")
bg.inputs["Color"].default_value = (0.72, 0.71, 0.69, 1.0)
bg.inputs["Strength"].default_value = 0.55
wout = wnodes.new("ShaderNodeOutputWorld")
wlinks.new(bg.outputs["Background"], wout.inputs["Surface"])

def add_area_light(name, loc, target, energy, size, color=(1.0, 1.0, 1.0)):
    ldata = bpy.data.lights.new(name=name, type='AREA')
    ldata.energy = energy
    ldata.size = size
    ldata.color = color
    lobj = bpy.data.objects.new(name=name, object_data=ldata)
    scene.collection.objects.link(lobj)
    lobj.location = Vector(loc)
    direction = Vector(target) - lobj.location
    lobj.rotation_euler = direction.to_track_quat('-Z', 'Y').to_euler()
    return lobj

# 3-point studio softbox rig for crisp metallic speculars
add_area_light("KeyLight",  ( 0.18, -0.24,  0.26), (0.0, 0.0, 0.0), energy=14.0, size=0.22, color=(1.0, 0.98, 0.94))
add_area_light("FillLight", (-0.26, -0.18,  0.10), (0.0, 0.0, 0.0), energy=5.5,  size=0.35, color=(0.92, 0.95, 1.0))
add_area_light("RimLight",  (-0.12,  0.28,  0.18), (0.0, 0.0, 0.0), energy=18.0, size=0.18, color=(0.88, 0.93, 1.0))

# Camera
cam_data = bpy.data.cameras.new("PenCam")
cam_data.lens = 68.0
cam_obj = bpy.data.objects.new("PenCam", cam_data)
scene.collection.objects.link(cam_obj)
scene.camera = cam_obj

def ease(progress, delay):
    span = max(0.05, 1.0 - delay)
    t = max(0.0, min(1.0, (progress - delay) / span))
    return t * t * (3.0 - 2.0 * t)

for i in range(FRAME_COUNT):
    p = i / (FRAME_COUNT - 1)

    # Apply staggered explosion to all 9 parts
    for key, offset, delay, twist_deg, stretch_x in SPECS:
        e = ease(p, delay)
        for obj in parts.get(key, []):
            bl = base_loc[obj.name]
            br = base_rot[obj.name]
            bs = base_scale[obj.name]
            obj.location = Vector((
                bl.x + offset[0] * e,
                bl.y + offset[1] * e,
                bl.z + offset[2] * e,
            ))
            obj.rotation_euler = (
                br.x + math.radians(twist_deg * e),
                br.y,
                br.z,
            )
            obj.scale = Vector((
                bs.x * (1.0 + stretch_x * e),
                bs.y,
                bs.z,
            ))

    # Subtle cinematic camera pull-back & 3/4 angle sweep as it explodes
    radius = 0.25 + 0.12 * p
    yaw = math.radians(-16.0 + 26.0 * p)
    pitch = math.radians(16.0 + 6.0 * p)
    eye = Vector((
        math.cos(pitch) * math.sin(yaw) * radius,
        -math.cos(pitch) * math.cos(yaw) * radius,
        math.sin(pitch) * radius,
    ))
    cam_obj.location = eye
    cam_obj.rotation_euler = (Vector((0.0, 0.0, 0.0)) - eye).to_track_quat('-Z', 'Y').to_euler()

    out_path = OUTPUT_DIR / f"pen_{i:02d}.webp"
    scene.render.filepath = str(out_path)
    bpy.ops.render.render(write_still=True)

print(f"Rendered {FRAME_COUNT} frames to {OUTPUT_DIR}")
