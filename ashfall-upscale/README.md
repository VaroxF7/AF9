# Ashfall Upscale

## NVIDIA DLSS

DLSS Super Resolution and DLAA run on NVIDIA RTX cards, on 64-bit Windows, with Minecraft's Vulkan renderer.
On other cards the option is hidden; the backend tooltip and the log (`AshfallUpscale/DLSS`) say why.

NVIDIA's files are not in this repository, because they are under NVIDIA's own licence. Get the SDK archive
(2.14.x) from <https://github.com/NVIDIA-RTX/Streamline/releases> and use one of these:

- **For one PC:** copy `sl.interposer.dll`, `sl.common.dll`, `sl.dlss.dll` and `nvngx_dlss.dll` from the SDK's `bin/x64`
  into `ashfall_upscale/natives` in the Minecraft instance folder.
- **Inside the jar:** `sh gradlew build -PstreamlineSdk=/path/to/unpacked/sdk`. This also packs NVIDIA's licence
  texts. Read them before you give that jar to anyone.

While DLSS is available, Minecraft presents through Vulkan even if "prefer DXGI" is on: DLSS needs a call in every
Vulkan present. Streamline writes its own log to `logs/streamline`.
