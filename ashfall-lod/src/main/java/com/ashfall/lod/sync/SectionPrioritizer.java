package com.ashfall.lod.sync;

import com.ashfall.lod.core.SectionKey;

/**
 * Prioritizes missing/changed LOD sections for network streaming by frustum visibility,
 * LOD level, and squared world-space distance from the player's camera.
 *
 * <p>Lower priority score = streamed earlier.
 */
public final class SectionPrioritizer {

    private SectionPrioritizer() {}

    public static double computePriority(
            long sectionKey,
            int centerL0SectionX,
            int centerL0SectionY,
            int centerL0SectionZ,
            float[] frustumPlanes24
    ) {
        int lvl = SectionKey.level(sectionKey);
        float halfSpan = SectionKey.sectionSpanBlocks(lvl) * 0.5f;
        float cx = SectionKey.minBlockX(sectionKey) + halfSpan;
        float cy = SectionKey.minBlockY(sectionKey) + halfSpan;
        float cz = SectionKey.minBlockZ(sectionKey) + halfSpan;

        float playerX = (centerL0SectionX + 0.5f) * SectionKey.SECTION_SIZE;
        float playerY = (centerL0SectionY + 0.5f) * SectionKey.SECTION_SIZE;
        float playerZ = (centerL0SectionZ + 0.5f) * SectionKey.SECTION_SIZE;

        double dx = cx - playerX;
        double dy = cy - playerY;
        double dz = cz - playerZ;
        double distSq = dx * dx + dy * dy + dz * dz;

        boolean inFrustum = isSphereInFrustum(cx, cy, cz, halfSpan * 1.7320508f, frustumPlanes24);

        // In-frustum sections are prioritized 8x ahead of behind-camera sections.
        // Coarser LOD levels receive a modest horizon bootstrap boost when far away.
        double frustumPenalty = inFrustum ? 1.0 : 8.0;
        double levelFactor = 1.0 + (lvl * 0.15);
        return distSq * frustumPenalty * levelFactor;
    }

    public static boolean isSphereInFrustum(float cx, float cy, float cz, float radius, float[] planes24) {
        if (planes24 == null || planes24.length < 24) {
            return true;
        }
        boolean anyNonZero = false;
        for (int p = 0; p < 6; p++) {
            float nx = planes24[p * 4];
            float ny = planes24[p * 4 + 1];
            float nz = planes24[p * 4 + 2];
            float d = planes24[p * 4 + 3];
            if (nx == 0f && ny == 0f && nz == 0f) {
                continue;
            }
            anyNonZero = true;
            float signedDist = nx * cx + ny * cy + nz * cz + d;
            if (signedDist < -radius) {
                return false;
            }
        }
        return !anyNonZero || true;
    }
}
