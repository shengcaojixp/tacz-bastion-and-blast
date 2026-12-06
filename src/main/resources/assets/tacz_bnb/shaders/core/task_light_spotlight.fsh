#version 150

uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform mat4 InvProjMat;
uniform float LightCount;
uniform float VolumetricSteps;

uniform vec4 LightOrigin0;
uniform vec4 SpotDir0;
uniform vec4 LightOrigin1;
uniform vec4 SpotDir1;
uniform vec4 LightOrigin2;
uniform vec4 SpotDir2;
uniform vec4 LightOrigin3;
uniform vec4 SpotDir3;
uniform vec4 LightOrigin4;
uniform vec4 SpotDir4;
uniform vec4 LightOrigin5;
uniform vec4 SpotDir5;
uniform vec4 LightOrigin6;
uniform vec4 SpotDir6;
uniform vec4 LightOrigin7;
uniform vec4 SpotDir7;
uniform vec3 SpotColor0;
uniform vec3 SpotColor1;
uniform vec3 SpotColor2;
uniform vec3 SpotColor3;
uniform vec3 SpotColor4;
uniform vec3 SpotColor5;
uniform vec3 SpotColor6;
uniform vec3 SpotColor7;

in vec2 texCoord;

out vec4 fragColor;

vec3 evalBeam(vec3 viewPos, vec3 normal, vec4 originRange, vec4 dirPower, vec3 tint) {
    vec3 origin = originRange.xyz;
    float maxRange = originRange.w;
    vec3 spotDir = dirPower.xyz;
    float power = dirPower.w;

    vec3 toPixel = viewPos - origin;
    float dist = length(toPixel);
    if (dist > maxRange || dist < 0.05) {
        return vec3(0.0);
    }
    vec3 dir = toPixel / dist;
    float cosTheta = dot(dir, normalize(spotDir));

    // 匹配 Princeton Tec Charge MPLS（~55 流明大泛光任务灯）：宽柔泛光 + 平滑主光束，无死硬聚光芯
    float wideSpill = smoothstep(0.680, 0.900, cosTheta) * 0.34;
    float mainBeam = smoothstep(0.890, 0.965, cosTheta) * 0.85;
    float hotspot = smoothstep(0.965, 0.994, cosTheta) * 0.55;
    float cone = wideSpill + mainBeam + hotspot;
    if (cone <= 0.001) {
        return vec3(0.0);
    }

    float ndotl = clamp(dot(normal, -dir), 0.22, 1.0);
    float atten = pow(clamp(1.0 - dist / max(maxRange, 1.0), 0.0, 1.0), 1.50);
    float wallFade = smoothstep(maxRange, max(0.05, maxRange - 0.6), dist);

    return tint * (cone * ndotl * atten * wallFade * power);
}

// 屏幕空间真 3D 体积光圆锥散射积分（使用近裁剪面真实射线起点 rayOrigin，彻底消除 View Bobbing / 相机摇晃导致的偏移）
vec3 evalVolumetric(vec3 rayOrigin, vec3 rayDir, float maxRayDist, vec4 originRange, vec4 dirPower, vec3 tint, float jitter) {
    vec3 origin = originRange.xyz;
    float maxRange = originRange.w;
    vec3 spotDir = normalize(dirPower.xyz);
    float power = dirPower.w;

    float isFirstPerson = step(length(origin - rayOrigin), 0.45);
    float volRange = min(maxRange, 4.8);

    // 用光锥中点包围球紧致裁剪积分区间，配合 28 步密集采样消除尖端颗粒噪点
    vec3 coneMid = origin + spotDir * (volRange * 0.45);
    float boundR = volRange * 0.52;
    float tMid = dot(coneMid - rayOrigin, rayDir);
    float tStart = max(isFirstPerson > 0.5 ? 0.55 : 0.02, tMid - boundR);
    float tEnd = min(maxRayDist, tMid + boundR);
    if (tEnd <= tStart) {
        return vec3(0.0);
    }

    int stepCount = int(clamp(VolumetricSteps + 0.5, 1.0, 48.0));
    float dt = (tEnd - tStart) / float(stepCount);
    float accum = 0.0;
    float smoothJitter = 0.25 + 0.50 * jitter;
    for (int i = 0; i < 48; i++) {
        if (i >= stepCount) {
            break;
        }
        float t = tStart + (float(i) + smoothJitter) * dt;
        vec3 v = (rayOrigin + rayDir * t) - origin;
        float d = length(v);
        if (d > 0.02 && d < volRange) {
            float cosA = dot(v / d, spotDir);
            // 空气体积光锥收紧到主光束核心角度(~22°)，避免过宽的雾团绕过鼻梁/NVG显得像在另一侧
            float cone = smoothstep(0.925, 0.985, cosA);
            float nearBoost = 1.0 + 1.40 * exp(-d * 2.5);
            float fpFadeIn = isFirstPerson > 0.5 ? smoothstep(0.55, 1.45, t) : 1.0;
            float falloff = exp(-d * 0.70) * pow(1.0 - d / volRange, 1.35) * nearBoost * fpFadeIn;
            accum += cone * falloff;
        }
    }
    float fpScale = mix(1.0, 0.15, isFirstPerson);
    return tint * (accum * dt * power * 0.22 * fpScale);
}

void main() {
    vec3 sceneCol = texture(DiffuseSampler, texCoord).rgb;
    float depth = texture(DepthSampler, texCoord).r;
    if (LightCount < 0.5) {
        fragColor = vec4(sceneCol, 1.0);
        return;
    }

    bool isSky = depth >= 0.99999;
    float sampleDepth = isSky ? 1.0 : depth;
    vec4 nearClip = vec4(texCoord * 2.0 - 1.0, -1.0, 1.0);
    vec4 nearViewH = InvProjMat * nearClip;
    vec3 rayOrigin = nearViewH.xyz / nearViewH.w;
    vec4 clipPos = vec4(texCoord * 2.0 - 1.0, sampleDepth * 2.0 - 1.0, 1.0);
    vec4 viewPosH = InvProjMat * clipPos;
    vec3 viewPos = viewPosH.xyz / viewPosH.w;
    vec3 rayVec = viewPos - rayOrigin;
    float maxRayDist = isSky ? 28.0 : length(rayVec);
    vec3 rayDir = normalize(rayVec);

    // Interleaved gradient noise 消除步进条纹
    float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));

    vec3 totalLight = vec3(0.0);
    if (!isSky) {
        vec3 dpdx = dFdx(viewPos);
        vec3 dpdy = dFdy(viewPos);
        vec3 normal = normalize(cross(dpdx, dpdy));
        if (LightCount > 0.5) totalLight += evalBeam(viewPos, normal, LightOrigin0, SpotDir0, SpotColor0);
        if (LightCount > 1.5) totalLight += evalBeam(viewPos, normal, LightOrigin1, SpotDir1, SpotColor1);
        if (LightCount > 2.5) totalLight += evalBeam(viewPos, normal, LightOrigin2, SpotDir2, SpotColor2);
        if (LightCount > 3.5) totalLight += evalBeam(viewPos, normal, LightOrigin3, SpotDir3, SpotColor3);
        if (LightCount > 4.5) totalLight += evalBeam(viewPos, normal, LightOrigin4, SpotDir4, SpotColor4);
        if (LightCount > 5.5) totalLight += evalBeam(viewPos, normal, LightOrigin5, SpotDir5, SpotColor5);
        if (LightCount > 6.5) totalLight += evalBeam(viewPos, normal, LightOrigin6, SpotDir6, SpotColor6);
        if (LightCount > 7.5) totalLight += evalBeam(viewPos, normal, LightOrigin7, SpotDir7, SpotColor7);
    }

    vec3 totalVol = vec3(0.0);
    if (VolumetricSteps > 0.5) {
        if (LightCount > 0.5) totalVol += evalVolumetric(rayOrigin, rayDir, maxRayDist, LightOrigin0, SpotDir0, SpotColor0, jitter);
        if (LightCount > 1.5) totalVol += evalVolumetric(rayOrigin, rayDir, maxRayDist, LightOrigin1, SpotDir1, SpotColor1, jitter);
        if (LightCount > 2.5) totalVol += evalVolumetric(rayOrigin, rayDir, maxRayDist, LightOrigin2, SpotDir2, SpotColor2, jitter);
        if (LightCount > 3.5) totalVol += evalVolumetric(rayOrigin, rayDir, maxRayDist, LightOrigin3, SpotDir3, SpotColor3, jitter);
        if (LightCount > 4.5) totalVol += evalVolumetric(rayOrigin, rayDir, maxRayDist, LightOrigin4, SpotDir4, SpotColor4, jitter);
        if (LightCount > 5.5) totalVol += evalVolumetric(rayOrigin, rayDir, maxRayDist, LightOrigin5, SpotDir5, SpotColor5, jitter);
        if (LightCount > 6.5) totalVol += evalVolumetric(rayOrigin, rayDir, maxRayDist, LightOrigin6, SpotDir6, SpotColor6, jitter);
        if (LightCount > 7.5) totalVol += evalVolumetric(rayOrigin, rayDir, maxRayDist, LightOrigin7, SpotDir7, SpotColor7, jitter);
    }

    vec3 added = sceneCol * (totalLight * 3.2) + totalLight * 0.025 + totalVol;
    vec3 compressedAdded = added / (1.0 + max(sceneCol + added - vec3(0.65), vec3(0.0)) * 0.90);
    vec3 lit = sceneCol + compressedAdded;
    fragColor = vec4(min(lit, vec3(1.0)), 1.0);
}
