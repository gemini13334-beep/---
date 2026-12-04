#version 140

in highp vec4 var_position;
in mediump vec3 var_normal;
in mediump vec2 var_texcoord0;
in mediump vec4 var_color;
in highp vec3 var_world;

// Passed to /builtins/materials/lighting.glsl. Its helper functions use this
// matrix to transform light positions and directions from world to view space.
in highp mat4 var_view;

// Homogeneous shadow texture coordinates produced by the receiver vertex shader.
// The perspective divide is performed per fragment.
in highp vec4 var_shadow_coord;

out vec4 out_fragColor;

uniform mediump sampler2D tex0;
uniform mediump sampler2D tex1;
uniform highp sampler2D shadow_map;

uniform fs_uniforms
{
	mediump vec4 tint;

	// xy = reciprocal shadow-map width and height.
	highp vec4 shadow_texel_size;

	// x = PCF kernel width (1, 3, or 5)
	// y = PCF sample spacing in shadow-map texels
	// z = minimum receiver bias
	// w = slope/normal-dependent receiver bias
	highp vec4 shadow_params;
};

#include "/example/materials/shadows.glsl"

void main()
{
    vec3 surface = var_color.rgb * tint.rgb;
    vec2 p = var_world.xz;
    float grain = fract(sin(dot(floor(p*53.0), vec2(12.9898,78.233))) * 43758.5453);
    float broad = sin(p.x*1.63 + sin(p.y*.51)*3.1) * cos(p.y*.77);
    float fine = sin(p.y*18.8 + sin(p.x*11.3)*5.5) * sin(p.x*27.4);
    float paint = var_color.a;
    float ground = 1.0 - smoothstep(.29,.34,paint);
    float concrete = smoothstep(.38,.41,paint) * (1.0-smoothstep(.55,.58,paint));
    float metal = smoothstep(.60,.64,paint)*(1.0-smoothstep(.76,.79,paint));
    float glass = smoothstep(.79,.81,paint)*(1.0-smoothstep(.86,.90,paint));
    vec3 normal = normalize(var_normal);
    vec3 world_normal = transpose(mat3(var_view))*normal;
    if (ground > .01) {
        vec3 pavement = texture(tex0,p*.18).rgb;
        vec3 detailed = texture(tex0,vec2(p.x+p.y,-p.x+p.y)*.27).rgb;
        float paving = dot(.72*pavement+.28*detailed,vec3(.2126,.7152,.0722));
        float street = .46 + .99*paving + .12*broad + .06*grain + .03*fine;
        surface *= mix(1.0,street,ground);
    }
    if (concrete > .01) {
        vec3 weights = abs(world_normal);
        vec2 uv = weights.y > .64 ? p*.49 : weights.x>weights.z ? var_world.zy*.53 : var_world.xy*.53;
        vec3 plaster = texture(tex1,uv).rgb;
        surface *= mix(vec3(1.0),.55+plaster*.86,concrete);
    }
    if (metal > .01) {
        float weathering = .85 + .15*broad + .12*grain;
        float stain = smoothstep(.79,.97,abs(sin(p.x*.9+sin(p.y*.78)*1.5))) * .49;
        surface = mix(surface*weathering, surface*vec3(1.35,.78,.61), stain*metal);
    }
    vec3 to_sun = normalize(mat3(var_view) * vec3(-27.0,36.0,19.0));
    vec3 to_eye = normalize(-var_position.xyz);
    float diffuse = max(dot(normal,to_sun),0.0);
    float shadow = directional_shadow_visibility(shadow_map,var_shadow_coord,
        shadow_texel_size.xy,shadow_params,normal,to_sun);
    float rim = pow(1.0-max(0.0,dot(normal,to_eye)),2.0) * (1.0-ground);
    vec3 sky = vec3(.42,.55,.72) * (.77+.19*max(0.0,normal.y));
    vec3 key = vec3(1.72,1.27,.82) * diffuse * shadow;
    float specular = pow(max(dot(normal,normalize(to_sun+to_eye)),0.0),17.0);
    float spec_strength = ground * smoothstep(.02,.062,surface.b-surface.r)*.19;
    vec3 lit = surface*(sky+key) + vec3(.29,.40,.49)*rim*.19 + vec3(.31,.44,.53)*specular*shadow*(spec_strength+metal*.065) + vec3(.035,.22,.29)*glass;
    vec3 result = pow(1.0-exp(-max(vec3(0.0),lit)*1.20), vec3(.4545));
    float fog = smoothstep(21.0, 58.0, -var_position.z);
    out_fragColor = vec4(mix(result,vec3(.30,.35,.40),fog*.66),1.0);
}
