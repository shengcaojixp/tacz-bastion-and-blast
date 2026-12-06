#version 150

uniform sampler2D DiffuseSampler;
uniform sampler2D ThermalSampler;
uniform sampler2D HandDepthSampler;
uniform sampler2D WorldDepthSampler;
uniform float Aspect;
uniform float Intensity;
uniform float Time;
uniform float BootBloom;
uniform float PhosphorType;
uniform float TubeShape;
uniform vec2 TexelSize;
uniform float GrainScale;
uniform float ThermalFusion;

in vec2 texCoord;

out vec4 fragColor;

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float luminance(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}

// 轻量 8 邻域强光溢出采样（使用 Mipmap LOD 2.0 过滤单像素颗粒闪烁，仅对成片高亮度发光体产生光晕）
float sampleBrightBloom(vec2 uv) {
    vec2 r1 = TexelSize * 6.0;
    vec2 r2 = TexelSize * 14.0;
    float acc = 0.0;
    acc += max(0.0, luminance(textureLod(DiffuseSampler, uv + vec2(r1.x, 0.0), 2.0).rgb) - 0.86);
    acc += max(0.0, luminance(textureLod(DiffuseSampler, uv - vec2(r1.x, 0.0), 2.0).rgb) - 0.86);
    acc += max(0.0, luminance(textureLod(DiffuseSampler, uv + vec2(0.0, r1.y), 2.0).rgb) - 0.86);
    acc += max(0.0, luminance(textureLod(DiffuseSampler, uv - vec2(0.0, r1.y), 2.0).rgb) - 0.86);
    acc += max(0.0, luminance(textureLod(DiffuseSampler, uv + vec2(r2.x, r2.y), 2.0).rgb) - 0.86) * 0.75;
    acc += max(0.0, luminance(textureLod(DiffuseSampler, uv + vec2(-r2.x, r2.y), 2.0).rgb) - 0.86) * 0.75;
    acc += max(0.0, luminance(textureLod(DiffuseSampler, uv + vec2(r2.x, -r2.y), 2.0).rgb) - 0.86) * 0.75;
    acc += max(0.0, luminance(textureLod(DiffuseSampler, uv + vec2(-r2.x, -r2.y), 2.0).rgb) - 0.86) * 0.75;
    return acc * 0.42;
}

// 模拟现代军用像增强管自动门控（Auto-Gating / ABC）：通过 Mipmap 降采样均值测光，防止单像素颗粒造成晃动闪烁
float sampleAutoGate() {
    float s = luminance(textureLod(DiffuseSampler, vec2(0.50, 0.50), 6.5).rgb)
            + luminance(textureLod(DiffuseSampler, vec2(0.30, 0.35), 6.5).rgb)
            + luminance(textureLod(DiffuseSampler, vec2(0.70, 0.35), 6.5).rgb)
            + luminance(textureLod(DiffuseSampler, vec2(0.30, 0.65), 6.5).rgb)
            + luminance(textureLod(DiffuseSampler, vec2(0.70, 0.65), 6.5).rgb);
    float avg = s * 0.20;
    return 1.0 - smoothstep(0.45, 0.92, avg) * 0.36;
}

// 单色磷光映射（彻底丢弃原色相，保留高反光材质纹理并仅让真强光过曝泛白）
vec3 mapPhosphor(float lum, float bloom, float autoGate, bool isWhitePhosphor) {
    if (isWhitePhosphor) {
        // 高对比冷冰白磷：软压缩高光保留白皮肤纹理细节，仅岩浆/强光进入纯白过曝
        float gatedLum = lum * autoGate;
        float wpBoost = pow(clamp(gatedLum * 0.96, 0.0, 1.35), 1.15) + bloom * 0.85;
        float wpHot = smoothstep(0.84, 1.30, wpBoost);
        vec3 darkCol = vec3(0.020, 0.042, 0.068);
        vec3 midCol  = vec3(0.660, 0.885, 0.975);
        vec3 hotCol  = vec3(0.985, 0.996, 1.000);
        vec3 base = mix(darkCol, midCol, clamp(wpBoost * 0.94, 0.0, 1.0));
        return mix(base, hotCol, wpHot);
    } else {
        float gatedLum = lum * autoGate;
        float boosted = pow(clamp(gatedLum * 1.04 + 0.02, 0.0, 1.35), 0.90) + bloom * 0.85;
        float overExp = smoothstep(0.84, 1.30, boosted);
        vec3 darkCol = vec3(0.015, 0.055, 0.020);
        vec3 midCol  = vec3(0.240, 0.930, 0.340);
        vec3 hotCol  = vec3(0.840, 1.000, 0.860);
        vec3 base = mix(darkCol, midCol, clamp(boosted * 0.98, 0.0, 1.0));
        return mix(base, hotCol, overExp);
    }
}

void main() {
    vec3 src = texture(DiffuseSampler, texCoord).rgb;
    if (Intensity <= 0.005) {
        fragColor = vec4(src, 1.0);
        return;
    }

    bool isWhitePhosphor = PhosphorType > 0.5;
    float rawLum = luminance(src);
    float bloom = sampleBrightBloom(texCoord);
    float autoGate = sampleAutoGate();
    float bootGain = 1.0 + min(BootBloom, 1.8) * 0.65;
    vec3 phosphor = mapPhosphor(rawLum * bootGain, bloom + min(BootBloom, 1.5) * 0.28, autoGate, isWhitePhosphor);

    // 细腻微光管闪烁噪点 + 极轻光电扫描线（外置电池包供电时降噪减半），开机高压起振瞬间噪点略增并随自动门控回落；强闪光弹冲击过曝泛白
    float grainBoost = 1.0 + min(BootBloom, 1.5) * 0.85;
    float grain = (hash12(gl_FragCoord.xy + fract(Time * 17.3) * 256.0) - 0.5) * (0.055 * GrainScale) * grainBoost;
    float scan = sin(gl_FragCoord.y * 1.05 + Time * 14.0) * 0.016 * grainBoost;
    float flashOverexp = smoothstep(0.88, 1.95, BootBloom);
    vec3 flashTint = isWhitePhosphor ? vec3(0.95, 0.99, 1.0) : vec3(0.82, 1.0, 0.86);
    phosphor = clamp(phosphor + grain + scan + min(BootBloom, 1.5) * 0.28, 0.0, 1.0);
    phosphor = mix(phosphor, flashTint, flashOverexp * 0.92);

    // ENVG-B 3D 热成像融合：对齐 TACZ scope_lens.fsh 的 30Hz 像素热噪点 + ironbow 色阶，并用第一人称手部深度遮挡
    if (ThermalFusion > 0.5) {
        ivec2 pixCoord = ivec2(gl_FragCoord.xy);
        float worldD = texelFetch(WorldDepthSampler, pixCoord, 0).r;
        float handD = texelFetch(HandDepthSampler, pixCoord, 0).r;
        vec4 therm = texture(ThermalSampler, texCoord);
        if (handD >= worldD - 0.000001 && therm.r > 0.05) {
            vec2 pixel = floor(gl_FragCoord.xy);
            float frame = floor(Time * 30.0);
            float tNoise = (fract(sin(dot(pixel, vec2(12.9898, 78.233)) + frame * 37.719) * 43758.5453) - 0.5) * 0.095;
            float heat = clamp(0.68 + rawLum * 0.30 + tNoise, 0.0, 1.0);
            vec3 purple = vec3(0.30, 0.025, 0.48);
            vec3 red = vec3(0.90, 0.10, 0.035);
            vec3 yellow = vec3(1.0, 0.82, 0.12);
            vec3 thermalCol;
            if (heat < 0.65) {
                thermalCol = mix(purple, red, clamp((heat - 0.35) / 0.30, 0.0, 1.0));
            } else if (heat < 0.85) {
                thermalCol = mix(red, yellow, (heat - 0.65) / 0.20);
            } else {
                thermalCol = mix(yellow, vec3(1.0), (heat - 0.85) / 0.15);
            }
            phosphor = mix(phosphor, thermalCol, 0.94);
        }
    }

    // 计算目镜遮罩（保证宽高比严格正圆，圆孔外部彻底压黑或裸眼暗夜余光）
    vec2 p = (texCoord - 0.5) * vec2(Aspect, 1.0);
    float tubeMask = 1.0;
    vec3 outsideCol = vec3(0.0);

    if (TubeShape < 0.5) {
        // TubeShape 0: PVS-7 单管双目 / 经典单圆（圆孔外纯黑；适当放宽横向覆盖至 ~66% 兼顾作战视野）
        float d = length(p);
        tubeMask = 1.0 - smoothstep(0.565, 0.605, d);
        float innerFalloff = 1.0 - smoothstep(0.38, 0.59, d) * 0.22;
        phosphor *= innerFalloff;
    } else if (TubeShape < 1.5) {
        // TubeShape 1: 拟真双目融合（左偏单目绿磷 + 镜筒黑环 + 外围低对比度暗夜裸眼余光，不染绿）
        vec2 pMono = p - vec2(-0.042 * Aspect, 0.0);
        float d = length(pMono);
        tubeMask = 1.0 - smoothstep(0.495, 0.532, d);
        float barrelRing = smoothstep(0.475, 0.510, d) * (1.0 - smoothstep(0.515, 0.555, d));
        float periphVignette = 1.0 - smoothstep(0.48, 0.98, length(p)) * 0.42;
        outsideCol = mix(vec3(rawLum * 0.34), src * 0.28, 0.45) * periphVignette;
        outsideCol *= (1.0 - barrelRing * 0.85);
        phosphor *= (1.0 - barrelRing * 0.70);
    } else if (TubeShape < 2.5) {
        // TubeShape 2: 写实 GPNVG-18 四管横向扇形拼接全景（左右外扩 97° 宽视场 + 上下轻微四圆交叠弧边与拼接暗影）
        float k = 0.06;
        float dInL = length(p - vec2(-0.18 * Aspect, 0.0)) - 0.56;
        float dInR = length(p - vec2( 0.18 * Aspect, 0.0)) - 0.56;
        float dOutL = length(p - vec2(-0.46 * Aspect, 0.0)) - 0.51;
        float dOutR = length(p - vec2( 0.46 * Aspect, 0.0)) - 0.51;
        float h1 = clamp(0.5 + 0.5 * (dInR - dInL) / k, 0.0, 1.0);
        float dMid = mix(dInR, dInL, h1) - k * h1 * (1.0 - h1);
        float h2 = clamp(0.5 + 0.5 * (dOutR - dOutL) / k, 0.0, 1.0);
        float dWings = mix(dOutR, dOutL, h2) - k * h2 * (1.0 - h2);
        float h3 = clamp(0.5 + 0.5 * (dWings - dMid) / k, 0.0, 1.0);
        float sdf = mix(dWings, dMid, h3) - k * h3 * (1.0 - h3);

        tubeMask = 1.0 - smoothstep(-0.045, 0.020, sdf);
        float edgeShade = 1.0 - smoothstep(-0.16, 0.01, sdf) * 0.34;
        // 中央双管与外翼管交叠处极淡的光学拼接暗影
        float seamL = exp(-abs(p.x + 0.31 * Aspect) * 16.0) * 0.07;
        float seamR = exp(-abs(p.x - 0.31 * Aspect) * 16.0) * 0.07;
        float seamC = exp(-abs(p.x) * 20.0) * 0.05;
        phosphor *= edgeShade * (1.0 - seamL - seamR - seamC);
    } else if (TubeShape > 3.5) {
        // TubeShape 4: 标准双目微交叠双圆融合（PVS-15 / PVS-31A / DTNVS / ENVG-B）：四周纯黑，保留明显小于四目全景的水平视野
        float k = 0.055;
        float dL = length(p - vec2(-0.115 * Aspect, 0.0)) - 0.535;
        float dR = length(p - vec2( 0.115 * Aspect, 0.0)) - 0.535;
        float h = clamp(0.5 + 0.5 * (dR - dL) / k, 0.0, 1.0);
        float sdf = mix(dR, dL, h) - k * h * (1.0 - h);

        tubeMask = 1.0 - smoothstep(-0.040, 0.020, sdf);
        float edgeShade = 1.0 - smoothstep(-0.15, 0.01, sdf) * 0.32;
        float seamC = exp(-abs(p.x) * 22.0) * 0.045;
        phosphor *= edgeShade * (1.0 - seamC);
    }

    vec3 nvgFinal = mix(outsideCol, phosphor, tubeMask);
    fragColor = vec4(mix(src, nvgFinal, clamp(Intensity, 0.0, 1.0)), 1.0);
}
