#!/usr/bin/env python3
"""
Procedural glTF 2.0 binary (.glb) generator for God's Eye 3D tactical actors.
Orientation convention: +Z forward, +Y up, +X right, scale 1:1 in meters.
Mirrored geometry flips triangle winding (never uses negative scale).
"""
import json
import math
import os
import struct

OUT_DIR = os.path.join("app", "src", "main", "assets", "globe", "models")


def vec_sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def vec_cross(a, b):
    return (
        a[1] * b[2] - a[2] * b[1],
        a[2] * b[0] - a[0] * b[2],
        a[0] * b[1] - a[1] * b[0],
    )


def vec_norm(v):
    l = math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
    if l < 1e-9:
        return (0.0, 1.0, 0.0)
    return (v[0] / l, v[1] / l, v[2] / l)


def vec_add(a, b):
    return (a[0] + b[0], a[1] + b[1], a[2] + b[2])


def signed_volume(tris):
    vol = 0.0
    for a, b, c in tris:
        cp = vec_cross(b, c)
        vol += (a[0] * cp[0] + a[1] * cp[1] + a[2] * cp[2]) / 6.0
    return vol


class MeshBuilder:
    def __init__(self, name, material_idx=0):
        self.name = name
        self.material_idx = material_idx
        self.tris = []

    def add_tri(self, a, b, c):
        self.tris.append((a, b, c))

    def add_quad(self, a, b, c, d):
        self.tris.append((a, b, c))
        self.tris.append((a, c, d))

    def add_box(self, cx, cy, cz, sx, sy, sz):
        hx, hy, hz = sx * 0.5, sy * 0.5, sz * 0.5
        p = [
            (cx - hx, cy - hy, cz - hz),  # 0
            (cx + hx, cy - hy, cz - hz),  # 1
            (cx + hx, cy + hy, cz - hz),  # 2
            (cx - hx, cy + hy, cz - hz),  # 3
            (cx - hx, cy - hy, cz + hz),  # 4
            (cx + hx, cy - hy, cz + hz),  # 5
            (cx + hx, cy + hy, cz + hz),  # 6
            (cx - hx, cy + hy, cz + hz),  # 7
        ]
        # Counter-clockwise outward winding
        self.add_quad(p[0], p[3], p[2], p[1])  # -Z back
        self.add_quad(p[4], p[5], p[6], p[7])  # +Z front
        self.add_quad(p[0], p[4], p[7], p[3])  # -X left
        self.add_quad(p[1], p[2], p[6], p[5])  # +X right
        self.add_quad(p[3], p[7], p[6], p[2])  # +Y top
        self.add_quad(p[0], p[1], p[5], p[4])  # -Y bottom

    def add_prism_loft(self, rings, cap_start=True, cap_end=True, ensure_outward=True):
        """Loft a list of closed vertex rings (each same length N) with outward winding."""
        local_tris = []
        n = len(rings[0])
        for ri in range(len(rings) - 1):
            r0 = rings[ri]
            r1 = rings[ri + 1]
            for i in range(n):
                j = (i + 1) % n
                a, b, c, d = r0[i], r0[j], r1[j], r1[i]
                local_tris.append((a, b, c))
                local_tris.append((a, c, d))
        if cap_start:
            r = rings[0]
            cx = sum(v[0] for v in r) / n
            cy = sum(v[1] for v in r) / n
            cz = sum(v[2] for v in r) / n
            center = (cx, cy, cz)
            for i in range(n):
                j = (i + 1) % n
                local_tris.append((center, r[j], r[i]))
        if cap_end:
            r = rings[-1]
            cx = sum(v[0] for v in r) / n
            cy = sum(v[1] for v in r) / n
            cz = sum(v[2] for v in r) / n
            center = (cx, cy, cz)
            for i in range(n):
                j = (i + 1) % n
                local_tris.append((center, r[i], r[j]))
        if ensure_outward and signed_volume(local_tris) < 0.0:
            local_tris = [(a, c, b) for (a, b, c) in local_tris]
        self.tris.extend(local_tris)

    def add_cylinder(self, cx, cy, cz, radius_bottom, radius_top, height, segments=12, axis="y"):
        rings = []
        for frac, rad in ((0.0, radius_bottom), (1.0, radius_top)):
            d = (frac - 0.5) * height
            ring = []
            for i in range(segments):
                ang = (2.0 * math.pi * i) / segments
                ca, sa = math.cos(ang) * rad, math.sin(ang) * rad
                if axis == "y":
                    ring.append((cx + ca, cy + d, cz + sa))
                elif axis == "z":
                    ring.append((cx + ca, cy + sa, cz + d))
                else:
                    ring.append((cx + d, cy + ca, cz + sa))
            rings.append(ring)
        self.add_prism_loft(rings)

    def add_wing_pair(self, root_pts, tip_pts, thickness_root, thickness_tip):
        """Adds +X wing and real mirrored -X wing with reversed winding (no negative scale)."""
        def make_airfoil_ring(pts, thick):
            # pts: leading edge, mid chord, trailing edge (x, y, z)
            le, mid, te = pts
            return [
                (le[0], le[1], le[2]),
                (mid[0], mid[1] + thick * 0.58, mid[2]),
                (te[0], te[1], te[2]),
                (mid[0], mid[1] - thick * 0.42, mid[2]),
            ]

        r0 = make_airfoil_ring(root_pts, thickness_root)
        r1 = make_airfoil_ring(tip_pts, thickness_tip)
        self.add_prism_loft([r0, r1], cap_start=True, cap_end=True, ensure_outward=True)

        # Real mirror across X plane (reverse vertex X and keep outward winding via signed_volume)
        mr0 = [(-v[0], v[1], v[2]) for v in r0]
        mr1 = [(-v[0], v[1], v[2]) for v in r1]
        self.add_prism_loft([mr0, mr1], cap_start=True, cap_end=True, ensure_outward=True)

    def add_mirrored_box(self, cx, cy, cz, sx, sy, sz):
        self.add_box(cx, cy, cz, sx, sy, sz)
        if abs(cx) > 1e-4:
            self.add_box(-cx, cy, cz, sx, sy, sz)

    def add_mirrored_cylinder(self, cx, cy, cz, rb, rt, h, segments=10, axis="z"):
        self.add_cylinder(cx, cy, cz, rb, rt, h, segments=segments, axis=axis)
        if abs(cx) > 1e-4:
            self.add_cylinder(-cx, cy, cz, rb, rt, h, segments=segments, axis=axis)

    def to_buffers(self):
        """Flat-shaded hard-edge normals per triangle for crisp tactical silhouette highlights."""
        positions = []
        normals = []
        indices = []
        min_v = [float("inf")] * 3
        max_v = [float("-inf")] * 3
        idx = 0
        for a, b, c in self.tris:
            n = vec_norm(vec_cross(vec_sub(b, a), vec_sub(c, a)))
            for v in (a, b, c):
                positions.extend(v)
                normals.extend(n)
                indices.append(idx)
                idx += 1
                for k in range(3):
                    if v[k] < min_v[k]:
                        min_v[k] = v[k]
                    if v[k] > max_v[k]:
                        max_v[k] = v[k]
        if not positions:
            min_v = [0.0, 0.0, 0.0]
            max_v = [0.0, 0.0, 0.0]
        return positions, normals, indices, min_v, max_v


def pbr_material(name, base_rgba, metallic=0.15, roughness=0.55, emissive=None):
    mat = {
        "name": name,
        "pbrMetallicRoughness": {
            "baseColorFactor": list(base_rgba),
            "metallicFactor": metallic,
            "roughnessFactor": roughness,
        },
        "doubleSided": False,
    }
    if emissive is not None:
        mat["emissiveFactor"] = list(emissive)
    return mat


def export_glb(filename, meshes, materials):
    bin_chunks = bytearray()
    buffer_views = []
    accessors = []
    primitives = []
    total_tris = 0

    def append_bytes(raw: bytes, target=None):
        offset = len(bin_chunks)
        bin_chunks.extend(raw)
        pad = (4 - (len(bin_chunks) % 4)) % 4
        if pad:
            bin_chunks.extend(b"\x00" * pad)
        bv = {"buffer": 0, "byteOffset": offset, "byteLength": len(raw)}
        if target is not None:
            bv["target"] = target
        bv_idx = len(buffer_views)
        buffer_views.append(bv)
        return bv_idx

    for m in meshes:
        pos, nrm, idx, mn, mx = m.to_buffers()
        if not idx:
            continue
        total_tris += len(idx) // 3
        pos_bytes = struct.pack(f"<{len(pos)}f", *pos)
        nrm_bytes = struct.pack(f"<{len(nrm)}f", *nrm)
        use_u32 = max(idx) > 65535
        if use_u32:
            idx_bytes = struct.pack(f"<{len(idx)}I", *idx)
            idx_comp = 5125
        else:
            idx_bytes = struct.pack(f"<{len(idx)}H", *idx)
            idx_comp = 5123

        bv_pos = append_bytes(pos_bytes, target=34962)
        bv_nrm = append_bytes(nrm_bytes, target=34962)
        bv_idx = append_bytes(idx_bytes, target=34963)

        acc_pos = len(accessors)
        accessors.append({
            "bufferView": bv_pos,
            "componentType": 5126,
            "count": len(pos) // 3,
            "type": "VEC3",
            "min": [round(x, 4) for x in mn],
            "max": [round(x, 4) for x in mx],
        })
        acc_nrm = len(accessors)
        accessors.append({
            "bufferView": bv_nrm,
            "componentType": 5126,
            "count": len(nrm) // 3,
            "type": "VEC3",
        })
        acc_idx = len(accessors)
        accessors.append({
            "bufferView": bv_idx,
            "componentType": idx_comp,
            "count": len(idx),
            "type": "SCALAR",
        })
        primitives.append({
            "attributes": {"POSITION": acc_pos, "NORMAL": acc_nrm},
            "indices": acc_idx,
            "material": m.material_idx,
        })

    gltf = {
        "asset": {"version": "2.0", "generator": "capitain_tactical_glb_gen"},
        "scene": 0,
        "scenes": [{"nodes": [0]}],
        "nodes": [{"name": filename.replace(".glb", ""), "mesh": 0}],
        "meshes": [{"name": filename.replace(".glb", ""), "primitives": primitives}],
        "materials": materials,
        "accessors": accessors,
        "bufferViews": buffer_views,
        "buffers": [{"byteLength": len(bin_chunks)}],
    }

    json_bytes = json.dumps(gltf, separators=(",", ":")).encode("utf-8")
    j_pad = (4 - (len(json_bytes) % 4)) % 4
    if j_pad:
        json_bytes += b" " * j_pad

    total_len = 12 + 8 + len(json_bytes) + 8 + len(bin_chunks)
    out = bytearray()
    out.extend(struct.pack("<III", 0x46546C67, 2, total_len))
    out.extend(struct.pack("<II", len(json_bytes), 0x4E4F534A))
    out.extend(json_bytes)
    out.extend(struct.pack("<II", len(bin_chunks), 0x004E4942))
    out.extend(bin_chunks)

    os.makedirs(OUT_DIR, exist_ok=True)
    path = os.path.join(OUT_DIR, filename)
    with open(path, "wb") as f:
        f.write(out)
    print(f"Wrote {path}: {total_tris} tris, {len(out)} bytes")


def build_vessel_ship():
    """Tactical maritime trawler/cargo ship (42 m long, +Z bow, +Y up)."""
    mats = [
        pbr_material("HullWhite", (0.86, 0.90, 0.93, 1.0), metallic=0.22, roughness=0.48),
        pbr_material("HullDark", (0.12, 0.17, 0.21, 1.0), metallic=0.35, roughness=0.58),
        pbr_material("DeckSlate", (0.28, 0.34, 0.38, 1.0), metallic=0.25, roughness=0.70),
        pbr_material("BeaconRed", (0.92, 0.22, 0.20, 1.0), metallic=0.1, roughness=0.35, emissive=(0.65, 0.10, 0.08)),
        pbr_material("BridgeGlass", (0.09, 0.24, 0.34, 1.0), metallic=0.85, roughness=0.14, emissive=(0.06, 0.22, 0.30)),
    ]
    hull = MeshBuilder("hull", 0)
    dark = MeshBuilder("waterline", 1)
    deck = MeshBuilder("deck", 2)
    red = MeshBuilder("accents", 3)
    glass = MeshBuilder("glass", 4)

    def hull_station(z, half_w, bottom_y, deck_y, chine_w_ratio=0.78):
        return [
            (0.0, bottom_y, z),
            (half_w * chine_w_ratio, bottom_y + 0.6, z),
            (half_w, deck_y - 0.8, z),
            (half_w * 1.04, deck_y, z),
            (0.0, deck_y, z),
            (-half_w * 1.04, deck_y, z),
            (-half_w, deck_y - 0.8, z),
            (-half_w * chine_w_ratio, bottom_y + 0.6, z),
        ]

    # Lofted hull from transom (-20 m) to flared bow (+21 m)
    hull.add_prism_loft([
        hull_station(-20.0, 4.1, 0.0, 4.6, 0.88),
        hull_station(-14.0, 5.2, -0.3, 4.9, 0.85),
        hull_station(-2.0, 5.6, -0.4, 5.2, 0.84),
        hull_station(9.0, 4.8, -0.2, 5.8, 0.72),
        hull_station(16.5, 2.5, 0.2, 6.7, 0.55),
        hull_station(21.2, 0.28, 1.2, 7.6, 0.35),
    ])

    # Dark lower boot stripe & keel collar
    dark.add_prism_loft([
        hull_station(-19.8, 4.25, -0.3, 1.7, 0.90),
        hull_station(-14.0, 5.35, -0.4, 1.8, 0.86),
        hull_station(-2.0, 5.75, -0.5, 1.9, 0.85),
        hull_station(9.0, 4.95, -0.3, 2.1, 0.74),
        hull_station(16.5, 2.65, 0.1, 2.5, 0.58),
        hull_station(20.6, 0.35, 1.0, 2.8, 0.40),
    ])

    # Recessed work deck well & bulwarks
    deck.add_box(0.0, 5.35, -8.0, 9.2, 0.5, 21.0)
    hull.add_mirrored_box(4.85, 6.1, -9.0, 0.65, 1.35, 19.0)
    hull.add_box(0.0, 6.0, -18.5, 9.4, 1.3, 0.8)

    # Forward forecastle & raised deckhouse
    hull.add_box(0.0, 6.8, 8.2, 7.8, 3.2, 9.5)
    hull.add_box(0.0, 9.6, 7.2, 6.6, 2.8, 7.2)
    hull.add_box(0.0, 12.1, 6.8, 5.8, 2.4, 5.2)

    # Wrap-around bridge windows
    glass.add_box(0.0, 12.35, 9.3, 5.4, 1.05, 0.45)
    glass.add_mirrored_box(2.86, 12.35, 7.2, 0.25, 1.0, 3.8)

    # Radar mast, crossbar, radome, funnel & gantry crane
    dark.add_cylinder(0.0, 15.6, 6.2, 0.42, 0.26, 5.2, segments=10, axis="y")
    dark.add_box(0.0, 16.4, 6.2, 4.4, 0.32, 0.42)
    hull.add_cylinder(0.0, 18.4, 6.2, 0.95, 0.72, 0.85, segments=12, axis="y")
    dark.add_box(0.0, 10.6, 1.5, 2.6, 4.8, 3.4)
    red.add_box(0.0, 12.6, 1.5, 2.75, 0.85, 3.55)
    # Cargo hold hatch + aft A-frame derrick
    deck.add_box(0.0, 5.9, -4.5, 5.6, 0.9, 6.8)
    dark.add_mirrored_box(3.4, 8.9, -14.2, 0.45, 7.2, 0.45)
    dark.add_box(0.0, 12.3, -14.2, 7.4, 0.55, 0.55)
    # Lifeboats (mirrored) + tactical beacon tips
    red.add_mirrored_cylinder(3.85, 9.2, 4.8, 0.65, 0.65, 3.8, segments=8, axis="z")
    red.add_box(0.0, 19.1, 6.2, 0.45, 0.45, 0.45)

    # Bow anchor winch
    dark.add_box(0.0, 6.5, 14.8, 2.6, 0.8, 1.8)

    export_glb("vessel_ship.glb", [hull, dark, deck, red, glass], mats)


def build_vessel_skiff():
    """Small distressed/patrol skiff (14 m long, overturned/profile hull + flare)."""
    mats = [
        pbr_material("SkiffHull", (0.90, 0.92, 0.94, 1.0), metallic=0.12, roughness=0.52),
        pbr_material("SkiffTrim", (0.85, 0.24, 0.18, 1.0), metallic=0.1, roughness=0.45, emissive=(0.55, 0.09, 0.06)),
        pbr_material("SkiffSeat", (0.20, 0.24, 0.28, 1.0), metallic=0.2, roughness=0.72),
    ]
    hull = MeshBuilder("skiff_hull", 0)
    trim = MeshBuilder("skiff_trim", 1)
    seat = MeshBuilder("skiff_seat", 2)

    def station(z, w, h):
        return [
            (0.0, h, z),
            (w * 0.72, h * 0.72, z),
            (w, 0.0, z),
            (0.0, 0.0, z),
            (-w, 0.0, z),
            (-w * 0.72, h * 0.72, z),
        ]

    hull.add_prism_loft([
        station(-7.0, 2.0, 1.8),
        station(-2.5, 2.35, 2.15),
        station(2.8, 2.05, 2.0),
        station(6.6, 0.45, 1.45),
    ])
    trim.add_box(0.0, 2.15, -0.5, 0.55, 0.32, 9.6)
    seat.add_box(0.0, 0.9, -4.5, 2.8, 0.65, 1.4)
    export_glb("vessel_skiff.glb", [hull, trim, seat], mats)


def build_aircraft_jet():
    """Tactical/commercial swept-wing jet (38 m long, +Z nose, +Y up)."""
    mats = [
        pbr_material("Airframe", (0.86, 0.91, 0.96, 1.0), metallic=0.42, roughness=0.34),
        pbr_material("AirframeDark", (0.17, 0.23, 0.28, 1.0), metallic=0.65, roughness=0.42),
        pbr_material("Canopy", (0.08, 0.25, 0.36, 1.0), metallic=0.88, roughness=0.12, emissive=(0.06, 0.22, 0.34)),
        pbr_material("NavCyan", (0.36, 0.88, 1.0, 1.0), metallic=0.1, roughness=0.25, emissive=(0.24, 0.76, 0.95)),
    ]
    body = MeshBuilder("body", 0)
    dark = MeshBuilder("dark", 1)
    canopy = MeshBuilder("canopy", 2)
    nav = MeshBuilder("nav", 3)

    def fuse_ring(z, rx, ry, cy=2.0):
        segs = 12
        ring = []
        for i in range(segs):
            a = (2.0 * math.pi * i) / segs
            ring.append((math.cos(a) * rx, cy + math.sin(a) * ry, z))
        return ring

    body.add_prism_loft([
        fuse_ring(-18.5, 0.35, 0.35, 2.3),
        fuse_ring(-13.5, 1.45, 1.55, 2.1),
        fuse_ring(-2.0, 2.15, 2.15, 2.0),
        fuse_ring(10.5, 2.05, 2.05, 2.0),
        fuse_ring(16.0, 1.25, 1.22, 1.85),
        fuse_ring(19.2, 0.18, 0.16, 1.75),
    ])

    # Swept main wings (real mirrored geometry)
    body.add_wing_pair(
        root_pts=[(1.9, 1.65, 5.4), (1.9, 1.78, 0.2), (1.9, 1.60, -4.4)],
        tip_pts=[(17.8, 2.45, -4.2), (17.8, 2.48, -5.6), (17.8, 2.40, -6.9)],
        thickness_root=0.92,
        thickness_tip=0.26,
    )
    # Horizontal tailplane
    body.add_wing_pair(
        root_pts=[(1.0, 2.25, -13.0), (1.0, 2.32, -15.4), (1.0, 2.22, -17.6)],
        tip_pts=[(6.8, 2.65, -16.8), (6.8, 2.68, -18.0), (6.8, 2.62, -19.0)],
        thickness_root=0.42,
        thickness_tip=0.16,
    )
    # Vertical fin
    fin_r0 = [(0.0, 3.3, -10.8), (0.38, 3.3, -14.8), (0.0, 3.3, -18.2), (-0.38, 3.3, -14.8)]
    fin_r1 = [(0.0, 9.6, -15.6), (0.14, 9.6, -17.4), (0.0, 9.6, -18.9), (-0.14, 9.6, -17.4)]
    body.add_prism_loft([fin_r0, fin_r1])

    # Cockpit windshield + twin engine nacelles + nav beacons
    canopy.add_box(0.0, 3.2, 13.6, 1.8, 0.95, 3.6)
    dark.add_mirrored_cylinder(6.4, 0.95, 1.2, 1.15, 0.98, 4.6, segments=12, axis="z")
    nav.add_mirrored_box(17.7, 2.55, -5.6, 0.55, 0.35, 1.1)
    nav.add_box(0.0, 9.7, -17.2, 0.35, 0.35, 0.75)

    export_glb("aircraft_jet.glb", [body, dark, canopy, nav], mats)


def build_satellite_orbiter():
    """Modular orbital station / ISS-inspired bus with dual solar wing banks."""
    mats = [
        pbr_material("SatAlloy", (0.86, 0.90, 0.94, 1.0), metallic=0.68, roughness=0.32),
        pbr_material("SolarGold", (0.84, 0.62, 0.22, 1.0), metallic=0.72, roughness=0.28, emissive=(0.14, 0.09, 0.02)),
        pbr_material("SatAccent", (0.28, 0.80, 0.98, 1.0), metallic=0.25, roughness=0.3, emissive=(0.18, 0.62, 0.85)),
    ]
    alloy = MeshBuilder("alloy", 0)
    solar = MeshBuilder("solar", 1)
    accent = MeshBuilder("accent", 2)

    # Integrated truss + pressurized modules
    alloy.add_box(0.0, 0.0, 0.0, 46.0, 1.8, 1.8)
    alloy.add_cylinder(0.0, 0.0, 0.0, 2.4, 2.4, 22.0, segments=12, axis="z")
    alloy.add_cylinder(0.0, 0.0, 6.2, 2.1, 2.1, 11.5, segments=10, axis="x")
    alloy.add_box(0.0, 0.0, -7.8, 12.0, 0.45, 3.6)  # radiators

    for ox in (14.5, 20.5):
        solar.add_mirrored_box(ox, 0.0, 8.8, 4.2, 0.32, 13.5)
        solar.add_mirrored_box(ox, 0.0, -8.8, 4.2, 0.32, 13.5)

    # Comms dish & docking ring beacon
    alloy.add_cylinder(0.0, 3.4, 2.5, 2.2, 0.45, 1.2, segments=12, axis="y")
    accent.add_cylinder(0.0, 0.0, 11.4, 1.1, 1.1, 0.6, segments=10, axis="z")

    export_glb("satellite_orbiter.glb", [alloy, solar, accent], mats)


def build_hazard_beacon():
    """Physical 3D incident/seismic/hazard pylon marker."""
    mats = [
        pbr_material("PylonBase", (0.16, 0.20, 0.25, 1.0), metallic=0.6, roughness=0.45),
        pbr_material("PylonGlow", (0.94, 0.27, 0.18, 1.0), metallic=0.15, roughness=0.25, emissive=(0.85, 0.20, 0.12)),
        pbr_material("PylonRim", (0.92, 0.95, 0.98, 1.0), metallic=0.5, roughness=0.35),
    ]
    base = MeshBuilder("base", 0)
    glow = MeshBuilder("glow", 1)
    rim = MeshBuilder("rim", 2)

    base.add_cylinder(0.0, 1.2, 0.0, 6.2, 4.4, 2.4, segments=6, axis="y")
    rim.add_cylinder(0.0, 2.7, 0.0, 4.9, 4.9, 0.6, segments=16, axis="y")
    glow.add_cylinder(0.0, 7.6, 0.0, 2.0, 0.5, 9.2, segments=6, axis="y")
    glow.add_cylinder(0.0, 13.2, 0.0, 1.25, 1.25, 1.25, segments=10, axis="y")

    export_glb("hazard_beacon.glb", [base, glow, rim], mats)


def main():
    build_vessel_ship()
    build_vessel_skiff()
    build_aircraft_jet()
    build_satellite_orbiter()
    build_hazard_beacon()


if __name__ == "__main__":
    main()
