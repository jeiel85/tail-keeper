"""앱이 쓰는 터널 셰이더와 그림을 PC 그래픽카드로 그려 한 장에 늘어놓는다.
쓰는 법: python tools/preview.py 나올파일.png 너비x높이 uGo=0,uLead=1 uWave=6 ...
상태마다 한 칸이고, 적지 않은 값은 '연결됨'과 같다."""
import base64, json, pathlib, re, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[1]
RES = ROOT / "app/src/main/res"
CHROME = r"C:\Program Files\Google\Chrome\Application\chrome.exe"
BASE = dict(uGo=0, uSpeed=1, uWave=100, uPower=1, uSparse=0, uLead=1, uTail=1, uAlarm=0, uClock=1)
ART = dict(uLit="tunnel_lit", uDark="tunnel_dark", uCar="tunnel_car", uGlow="tunnel_glow")

out, size, states = pathlib.Path(sys.argv[1]).resolve(), sys.argv[2], sys.argv[3:] or [""]
W, H = map(int, size.split("x"))
shots = [{**BASE, **{k: float(v) for k, v in (kv.split("=") for kv in s.split(",") if kv)}} for s in states]

src = (RES / "raw/tunnel.agsl").read_text(encoding="utf8")
src = src.replace("half4 main(float2 xy)", "vec4 shade(vec2 xy)").replace("uniform shader ", "uniform sampler2D ")
src = re.sub(r"\b(u(?:Lit|Dark|Car|Glow))\.eval\(", r"look(\1, ", src)
src = re.sub(r"\b(?:float|half)([234])\b", r"vec\1", src)
frag = ("#version 300 es\nprecision highp float;\nout vec4 o;\nvec4 look(sampler2D s, vec2 p){return texture(s,p/vec2(textureSize(s,0)));}\n"
        + src + "\nvoid main(){o=shade(vec2(gl_FragCoord.x,uSize.y-gl_FragCoord.y));}")
art = {k: "data:image/webp;base64," + base64.b64encode((RES / f"drawable-nodpi/{f}.webp").read_bytes()).decode() for k, f in ART.items()}
page = """<style>*{margin:0}body{background:#000;font-size:0;white-space:nowrap}pre{color:#f66;font:14px monospace;white-space:pre-wrap}</style><body><script>
const F=%s,S=%s,A=%s,W=%d,H=%d;const I={};for(const k in A){const i=new Image;i.src=A[k];i.style.display='none';document.body.append(i);I[k]=i}
addEventListener('load',()=>{const c=document.createElement('canvas');c.width=W;c.height=H;const g=c.getContext('webgl2',{preserveDrawingBuffer:true}),p=g.createProgram();
for(const[t,x]of[[g.VERTEX_SHADER,'#version 300 es\\nin vec2 a;void main(){gl_Position=vec4(a,0,1);}'],[g.FRAGMENT_SHADER,F]]){const h=g.createShader(t);g.shaderSource(h,x);g.compileShader(h);if(!g.getShaderParameter(h,g.COMPILE_STATUS)){const e=document.createElement('pre');e.textContent=g.getShaderInfoLog(h);document.body.prepend(e)}g.attachShader(p,h)}
g.linkProgram(p);g.useProgram(p);g.bindBuffer(g.ARRAY_BUFFER,g.createBuffer());g.bufferData(g.ARRAY_BUFFER,new Float32Array([-1,-1,3,-1,-1,3]),g.STATIC_DRAW);g.enableVertexAttribArray(0);g.vertexAttribPointer(0,2,g.FLOAT,false,0,0);
g.pixelStorei(g.UNPACK_PREMULTIPLY_ALPHA_WEBGL,true);let n=0;for(const k in I){g.activeTexture(g.TEXTURE0+n);g.bindTexture(g.TEXTURE_2D,g.createTexture());g.texImage2D(g.TEXTURE_2D,0,g.RGBA,g.RGBA,g.UNSIGNED_BYTE,I[k]);
for(const[a,b]of[[g.TEXTURE_MIN_FILTER,g.LINEAR],[g.TEXTURE_MAG_FILTER,g.LINEAR],[g.TEXTURE_WRAP_S,g.CLAMP_TO_EDGE],[g.TEXTURE_WRAP_T,g.CLAMP_TO_EDGE]])g.texParameteri(g.TEXTURE_2D,a,b);g.uniform1i(g.getUniformLocation(p,k),n++)}
g.uniform2f(g.getUniformLocation(p,'uSize'),W,H);for(const s of S){for(const k in s)g.uniform1f(g.getUniformLocation(p,k),s[k]);g.drawArrays(g.TRIANGLES,0,3);const v=document.createElement('canvas');v.width=W;v.height=H;v.getContext('2d').drawImage(c,0,0);document.body.append(v)}})</script>""" % (json.dumps(frag), json.dumps(shots), json.dumps(art), W, H)
with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as t:
    html = pathlib.Path(t) / "p.html"
    html.write_text(page, encoding="utf8")
    out.unlink(missing_ok=True)
    r = subprocess.run([CHROME, "--headless=new", "--enable-logging=stderr", "--use-angle=d3d11", "--ignore-gpu-blocklist", "--hide-scrollbars", "--no-first-run",
                        f"--user-data-dir={t}/u", f"--window-size={W * len(shots)},{H}", "--virtual-time-budget=8000",
                        f"--screenshot={out}", html.as_uri()], capture_output=True, text=True, timeout=90)
problems = [l for l in r.stderr.splitlines() if "CONSOLE" in l]
if problems or not out.exists():
    sys.exit("\n".join(problems) or r.stderr[-2000:])
