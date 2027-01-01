"""Small software renderer for previews and item icons (orthographic, nearest texel, z-buffer)."""
import numpy as np, math
def render(quads, tex, w, h, yaw=30, pitch=20, scale=None, roll=0, light=(-.45, .75, .5)):
    T = np.asarray(tex, float); th, tw = T.shape[:2]; q = np.array(quads)
    cy, sy, cp, sp, cr, sr = [f(math.radians(a)) for a in (yaw, pitch, roll) for f in (math.cos, math.sin)]
    M = np.array([[cr, -sr, 0], [sr, cr, 0], [0, 0, 1]]) @ np.array([[1, 0, 0], [0, cp, -sp], [0, sp, cp]]) @ np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    P = q[:, :, :3] @ M.T; Nn = q[:, :, 5:8] @ M.T; lo = P.reshape(-1, 3).min(0); hi = P.reshape(-1, 3).max(0)
    k = scale or min((w - 2) / (hi[0] - lo[0]), (h - 2) / (hi[1] - lo[1])); c = (lo + hi) / 2
    X = (P[:, :, 0] - c[0]) * k + w / 2; Y = h / 2 - (P[:, :, 1] - c[1]) * k; Z = P[:, :, 2]
    out = np.zeros((h, w, 4)); zb = np.full((h, w), -1e9); L = np.array(light) / np.linalg.norm(light)
    for i in range(len(q)):
        for a, b, d in ((0, 1, 2), (0, 2, 3)):
            x, y = X[i, [a, b, d]], Y[i, [a, b, d]]; D = (y[1] - y[2]) * (x[0] - x[2]) + (x[2] - x[1]) * (y[0] - y[2])
            if D > -1e-9 and D < 1e-9 or D > 0: continue
            x0, x1, y0, y1 = max(0, int(x.min())), min(w - 1, int(x.max()) + 1), max(0, int(y.min())), min(h - 1, int(y.max()) + 1)
            if x1 < x0 or y1 < y0: continue
            gy, gx = np.mgrid[y0:y1 + 1, x0:x1 + 1] + .5
            l0 = ((y[1] - y[2]) * (gx - x[2]) + (x[2] - x[1]) * (gy - y[2])) / D; l1 = ((y[2] - y[0]) * (gx - x[2]) + (x[0] - x[2]) * (gy - y[2])) / D; l2 = 1 - l0 - l1
            z = l0 * Z[i, a] + l1 * Z[i, b] + l2 * Z[i, d]; sub = zb[y0:y1 + 1, x0:x1 + 1]; ok = (l0 >= -1e-6) & (l1 >= -1e-6) & (l2 >= -1e-6) & (z > sub)
            if not ok.any(): continue
            at = lambda j: l0 * q[i, a, j] + l1 * q[i, b, j] + l2 * q[i, d, j]
            u = np.clip((at(3) * tw).astype(int), 0, tw - 1); v = np.clip((at(4) * th).astype(int), 0, th - 1)
            n = np.dstack([l0 * Nn[i, a, j] + l1 * Nn[i, b, j] + l2 * Nn[i, d, j] for j in range(3)]); sh = .5 + .55 * np.clip(n @ L, 0, 1)
            col = T[v, u].copy(); col[..., :3] *= sh[..., None]; out[y0:y1 + 1, x0:x1 + 1][ok] = col[ok]; sub[ok] = z[ok]
    return np.clip(out, 0, 255)
