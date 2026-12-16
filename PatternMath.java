package vamp.module.modules.render;

/**
 * The Chams patterns in Java (same maths as pattern() in chams.fsh), used to paint the body pattern texture
 * so bodies and first-person hands show the same pattern. Returns {line, cell}: line is 1 on a pattern line with a
 * soft glow falling off around it, cell is a per-cell value 0..1 (shading, or the phase of travelling pulses).
 * Patterns: 0 none, 1 shattered, 2 scales, 3 hex shield, 4 circuit, 5 galaxy, 6 hologram, 7 molten.
 * Galaxy and hologram are drawn in screen space by the shader, so their texture is plain.
 * (x, y) are in pattern cells.
 */
public final class PatternMath {
   private PatternMath() {
   }

   /** Pattern names in order (index = id). */
   public static final java.util.List<String> NAMES = java.util.List.of("None", "Shattered", "Scales", "Hex Shield", "Circuit", "Galaxy", "Hologram", "Molten");

   public static double[] sample(int id, double x, double y) {
      switch (id) {
         case 1: {
            double[] v = voronoi(x, y);
            double facet = 1 - clamp(v[0] / 0.75);
            return new double[]{Math.exp(-v[1] * 14), 0.55 * v[2] + 0.45 * facet};
         }
         case 2: {
            double r = 0.62, bestJ = -10000, dist = r, h = 0.5;
            double jy = Math.floor(y / 0.7);
            for (int dj = -1; dj <= 2; dj++) {
               double j = jy + dj;
               double off = mod(j, 2) * 0.5;
               double ix = Math.floor(x - off + 0.5);
               for (int di = -1; di <= 1; di++) {
                  double cx = ix + di + off, cy = j * 0.7;
                  double d = Math.hypot(x - cx, y - cy);
                  if (d < r && j > bestJ) {
                     bestJ = j;
                     dist = d;
                     h = hash12(ix + di, j);
                  }
               }
            }
            return new double[]{Math.exp(-(r - dist) * 20), (1 - dist / r) * 0.6 + h * 0.4};
         }
         case 3: {
            double rx = 1.0, ry = 1.7320508, hx = 0.5, hy = ry * 0.5;
            double ax = mod(x, rx) - hx, ay = mod(y, ry) - hy;
            double bx = mod(x - hx, rx) - hx, by = mod(y - hy, ry) - hy;
            boolean useA = ax * ax + ay * ay < bx * bx + by * by;
            double gx = useA ? ax : bx, gy = useA ? ay : by;
            double cidX = Math.floor((x - gx) * 4 + 0.5), cidY = Math.floor((y - gy) * 4 + 0.5);
            double edge = 0.5 - Math.max(Math.abs(gx) * 0.5 + Math.abs(gy) * 0.8660254, Math.abs(gx));
            return new double[]{Math.exp(-edge * 22), hash12(cidX, cidY)};
         }
         case 4: {
            double qx = x * 2, qy = y * 2;
            double cx = Math.floor(qx), cy = Math.floor(qy), fx = qx - cx, fy = qy - cy;
            double h = hash12(cx, cy);
            double on = hash12(cx + 7.1, cy + 7.1) >= 0.15 ? 1 : 0;
            double line, phase;
            if (h < 0.5) {
               line = Math.exp(-Math.pow(Math.abs(fy - 0.5) * 14, 2)) * on;
               phase = fract((cx + fx) * 0.125 + hash12(3.0, cy));
            } else {
               line = Math.exp(-Math.pow(Math.abs(fx - 0.5) * 14, 2)) * on;
               phase = fract((cy + fy) * 0.125 + hash12(cx, 5.0));
            }
            double pad = Math.exp(-Math.pow(Math.max(Math.hypot(fx - 0.5, fy - 0.5) - 0.12, 0) * 18, 2))
               * (hash12(cx + 3.3, cy + 3.3) >= 0.62 ? 1 : 0);
            return new double[]{Math.max(line, pad), phase};
         }
         case 7: {
            double[] v = voronoi(x * 0.8, y * 0.8);
            return new double[]{Math.exp(-v[1] * 9), v[2]};
         }
         case 5: {
            // galaxy for baked textures: soft nebula, no line
            double n = fbm(x * 0.35, y * 0.35);
            return new double[]{Math.pow(Math.max(0, fbm(x * 0.7 + 4, y * 0.7) - 0.45) * 2.2, 2), n};
         }
         case 6: {
            // hologram for baked textures: fine scanlines and a brighter band
            double scan = 0.5 + 0.5 * Math.sin(y * 9.0);
            double band = Math.exp(-Math.pow(fract(y * 0.12) - 0.5, 2) * 60);
            return new double[]{band * 0.8, 0.45 + 0.4 * scan};
         }
         default:
            return new double[]{0, 0.5};
      }
   }

   private static double vnoise(double x, double y) {
      double ix = Math.floor(x), iy = Math.floor(y), fx = x - ix, fy = y - iy;
      fx = fx * fx * (3 - 2 * fx);
      fy = fy * fy * (3 - 2 * fy);
      double a = hash12(ix, iy), b = hash12(ix + 1, iy), c = hash12(ix, iy + 1), d = hash12(ix + 1, iy + 1);
      return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fy;
   }

   private static double fbm(double x, double y) {
      double s = 0, a = 0.5;
      for (int i = 0; i < 5; i++) {
         s += a * vnoise(x, y);
         x = x * 2.03 + 13.7;
         y = y * 2.03 + 5.1;
         a *= 0.5;
      }
      return s;
   }

   /** {distance to nearest seed, distance to the border, random value of the cell}. */
   private static double[] voronoi(double x, double y) {
      double cx = Math.floor(x), cy = Math.floor(y), fx = x - cx, fy = y - cy;
      double d1 = 8, d2 = 8, bx = cx, by = cy;
      for (int j = -1; j <= 1; j++) {
         for (int i = -1; i <= 1; i++) {
            double[] h = hash22(cx + i, cy + j);
            double d = Math.hypot(i + 0.15 + 0.7 * h[0] - fx, j + 0.15 + 0.7 * h[1] - fy);
            if (d < d1) {
               d2 = d1;
               d1 = d;
               bx = cx + i;
               by = cy + j;
            } else if (d < d2) {
               d2 = d;
            }
         }
      }
      return new double[]{d1, d2 - d1, hash12(bx, by)};
   }

   private static double clamp(double v) {
      return Math.max(0, Math.min(1, v));
   }

   private static double fract(double v) {
      return v - Math.floor(v);
   }

   private static double mod(double a, double b) {
      return a - b * Math.floor(a / b);
   }

   private static double hash12(double px, double py) {
      double x = fract(px * 0.1031), y = fract(py * 0.1031), z = fract(px * 0.1031);
      double d = x * (y + 33.33) + y * (z + 33.33) + z * (x + 33.33);
      x += d;
      y += d;
      z += d;
      return fract((x + y) * z);
   }

   private static double[] hash22(double px, double py) {
      double x = fract(px * 0.1031), y = fract(py * 0.1030), z = fract(px * 0.0973);
      double d = x * (y + 33.33) + y * (z + 33.33) + z * (x + 33.33);
      x += d;
      y += d;
      z += d;
      return new double[]{fract((x + y) * z), fract((x + z) * y)};
   }
}
