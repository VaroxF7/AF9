#version 460 core

// Tier 2: Minimal Visibility Buffer Fragment Shader writing R32_UINT ID + hardware D32F Reverse-Z.

layout(location = 0) flat in uint vVisId;
layout(location = 0) out uint outVisId;

void main() {
    outVisId = vVisId;
}
