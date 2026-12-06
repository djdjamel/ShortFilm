package com.shortfilm.engine.effects

/**
 * OpenGL ES 2.0 shaders used by [GlTransitionRenderer] to composite two source textures
 * across a normalized transition progress `uProgress in [0.0, 1.0]`.
 */
object TransitionShaders {

    const val VERTEX_SHADER: String = """
        attribute vec4 aPosition;
        attribute vec2 aTexCoord;
        varying vec2 vTexCoord;
        void main() {
            gl_Position = aPosition;
            vTexCoord = aTexCoord;
        }
    """

    const val CROSS_DISSOLVE_FRAGMENT_SHADER: String = """
        precision mediump float;
        uniform sampler2D uTexA;
        uniform sampler2D uTexB;
        uniform float uProgress;
        varying vec2 vTexCoord;
        void main() {
            float alpha = smoothstep(0.0, 1.0, clamp(uProgress, 0.0, 1.0));
            vec4 colA = texture2D(uTexA, vTexCoord);
            vec4 colB = texture2D(uTexB, vTexCoord);
            gl_FragColor = mix(colA, colB, alpha);
        }
    """

    const val WHIP_PAN_FRAGMENT_SHADER: String = """
        precision mediump float;
        uniform sampler2D uTexA;
        uniform sampler2D uTexB;
        uniform float uProgress;
        uniform float uDirX;
        uniform float uDirY;
        varying vec2 vTexCoord;
        void main() {
            float p = clamp(uProgress, 0.0, 1.0);
            float alpha = smoothstep(0.0, 1.0, p);
            float blurBell = sin(p * 3.14159265);
            vec2 dir = vec2(uDirX, uDirY);
            vec2 stepOffset = dir * 0.018 * blurBell;

            vec4 sumA = vec4(0.0);
            vec4 sumB = vec4(0.0);
            float totalWeight = 0.0;
            for (int i = -3; i <= 3; i++) {
                float fi = float(i);
                float w = 1.0 - (abs(fi) / 4.0);
                vec2 uvA = clamp(vTexCoord + stepOffset * fi + dir * p * 0.16, 0.0, 1.0);
                vec2 uvB = clamp(vTexCoord - stepOffset * fi - dir * (1.0 - p) * 0.16, 0.0, 1.0);
                sumA += texture2D(uTexA, uvA) * w;
                sumB += texture2D(uTexB, uvB) * w;
                totalWeight += w;
            }
            vec4 blurredA = sumA / totalWeight;
            vec4 blurredB = sumB / totalWeight;
            gl_FragColor = mix(blurredA, blurredB, alpha);
        }
    """
}
