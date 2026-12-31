"""터널 셰이더를 PC 그래픽카드로 상태별로 그려 한 장에 늘어놓는다.
쓰는 법: python tools/tunnel_preview.py 나올파일.png"""
import json, pathlib, re, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[1]
CHROME = r"C:\Program Files\Google\Chrome\Application\chrome.exe"
W, H = 400, 866
STATES = [
    dict(uGo=11, uWave=60, uPower=1, uSparse=0, uAlarm=0, uClock=1),
    dict(uGo=12.4, uWave=60, uPower=1, uSparse=0, uAlarm=0, uClock=1),
    dict(uGo=11, uWave=9, uPower=1, uSparse=0, uAlarm=0.25, uClock=0.6),
    dict(uGo=11, uWave=0, uPower=0, uSparse=0, uAlarm=1, uClock=0.6),
    dict(uGo=11, uWave=60, uPower=1, uSparse=1, uAlarm=0, uClock=1),
]

src = (ROOT / "app/src/main/res/raw/tunnel.agsl").read_text(encoding="utf8")
src = src.replace("half4 main(float2 xy)", "vec4 shade(vec2 xy)")
src = re.sub(r"\b(?:float|half)([234])\b", r"vec\1", src)
frag = "#version 300 es\nprecision highp float;\nout vec4 o;\n" + src + "\nvoid main(){o=shade(vec2(gl_FragCoord.x,uSize.y-gl_FragCoord.y));}"
page = """<style>*{margin:0}body{background:#000;font-size:0}pre{color:#f66;font:14px monospace}</style><body><script>
const F=%s,S=%s,W=%d,H=%d;for(const s of S){const c=document.createElement('canvas');c.width=W;c.height=H;document.body.append(c);
const g=c.getContext('webgl2',{preserveDrawingBuffer:true}),p=g.createProgram();
for(const[t,x]of[[g.VERTEX_SHADER,'#version 300 es\\nin vec2 a;void main(){gl_Position=vec4(a,0,1);}'],[g.FRAGMENT_SHADER,F]]){const h=g.createShader(t);g.shaderSource(h,x);g.compileShader(h);if(!g.getShaderParameter(h,g.COMPILE_STATUS)){const e=document.createElement('pre');e.textContent=g.getShaderInfoLog(h);document.body.prepend(e)}g.attachShader(p,h)}
g.linkProgram(p);g.useProgram(p);g.bindBuffer(g.ARRAY_BUFFER,g.createBuffer());g.bufferData(g.ARRAY_BUFFER,new Float32Array([-1,-1,3,-1,-1,3]),g.STATIC_DRAW);g.enableVertexAttribArray(0);g.vertexAttribPointer(0,2,g.FLOAT,false,0,0);
g.uniform2f(g.getUniformLocation(p,'uSize'),W,H);for(const k in s)g.uniform1f(g.getUniformLocation(p,k),s[k]);g.drawArrays(g.TRIANGLES,0,3)}</script>""" % (json.dumps(frag), json.dumps(STATES), W, H)
out = pathlib.Path(sys.argv[1]).resolve()
with tempfile.TemporaryDirectory() as t:
    html = pathlib.Path(t) / "p.html"
    html.write_text(page, encoding="utf8")
    r = subprocess.run([CHROME, "--headless=new", "--use-angle=d3d11", "--ignore-gpu-blocklist", "--hide-scrollbars", "--no-first-run",
                        f"--user-data-dir={t}/u", f"--window-size={W * len(STATES)},{H}", "--virtual-time-budget=5000",
                        f"--screenshot={out}", html.as_uri()], capture_output=True, text=True, timeout=60)
if not out.exists():
    sys.exit(r.stderr[-2000:])
