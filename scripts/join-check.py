"""EnderFrameLib の無い相手とつながるかの実機の確認（EF10-1）。どれも本物の Minecraft を起こし、サーバーは 127.0.0.1 だけで受ける。

  python -I scripts/join-check.py [--kubejs] [--mc 26.1.2] [組…]

--kubejs は、この MOD のクライアントに KubeJS とサンプルのスクリプトを載せ、クライアントのスクリプトのページも見る（EF12-4）。

組（省略すると全部を上から順に。起きている Minecraft は、いつもサーバー 1 つとクライアント 1 つまで。ほかの Minecraft が動いていないときに流す）:
  to-vanilla    この MOD のクライアント → 素の Minecraft のサーバー
  to-neo        この MOD のクライアント → この MOD の無い NeoForge のサーバー
  from-vanilla  素の Minecraft のクライアント → この MOD（配布 JAR）のサーバー
  from-neo      この MOD の無い NeoForge のクライアント → 同じサーバー（EF10-5）
  version       版の違う EnderFrameLib のクライアント → 同じサーバー（入れない）
  tools-to-mod  DevTools も入れたクライアント → 同じサーバー（本体だけ。EF13-11）
  ai-refuses    配布 JAR の本体と DevTools のクライアント → 同じサーバー。AI のツール（MCP）が全て断り、出ると動く（EF13-8）

素の Minecraft は、ModDevGradle が Gradle の置き場所に取ったものを使う（先に 1 度組んでおく）。そこに無い部品は、Minecraft の一覧にある公式の場所から取る。サーバーの使用許諾は、run/eula.txt で同意済みのときだけ引き継ぐ。
起動先は build/（ほかの版は build/mc-<版>/）の joinRun。
"""
import hashlib, json, os, pathlib, secrets, shutil, socket, struct, subprocess, sys, time, urllib.request

sys.stdout.reconfigure(encoding='utf-8')
ROOT = pathlib.Path(__file__).resolve().parent.parent
CACHES = pathlib.Path(os.environ.get('GRADLE_USER_HOME') or pathlib.Path.home() / '.gradle') / 'caches'
NFRT = CACHES / 'neoformruntime'
WINDOWS = os.name == 'nt'
PORT, RCON_PORT = 25573, 25574
args = [a for a in sys.argv[1:] if a != '--kubejs']
KUBEJS = ['-PefKubejs'] if '--kubejs' in sys.argv else [] # クライアントだけに KubeJS を載せる
MC = '1.21.1'
if args[:1] == ['--mc']: MC, args = args[1], args[2:]
CASES = args or ['to-vanilla', 'to-neo', 'from-vanilla', 'from-neo', 'version', 'tools-to-mod', 'ai-refuses']
OUT = ROOT / 'build' / ('' if MC == '1.21.1' else f'mc-{MC}')
RUN = OUT / 'joinRun'
MANIFEST = json.loads((NFRT / f'artifacts/minecraft_{MC}_version_manifest.json').read_text('utf-8'))
PASSWORD = secrets.token_hex(16)
bad = []


def say(good, what):
    print(f"[join] {'合' if good else '否'} {what}", flush=True)
    if not good: bad.append(what)


def java():
    major = MANIFEST['javaVersion']['majorVersion']
    home = os.environ.get(f'JAVA_{major}_HOME')
    found = [pathlib.Path(home)] if home else sorted((CACHES.parent / 'jdks').glob(f'*-{major}-*'))
    for at in found:
        exe = at / 'bin' / ('java.exe' if WINDOWS else 'java')
        if exe.is_file(): return str(exe)
    raise SystemExit(f'Java {major} が無い（JAVA_{major}_HOME で場所を渡せる）')


def others():
    """動いている Minecraft（開発の起動・配布の起動・素の Minecraft）の番号。命令の行に出る、起動の型の名前で見分ける。"""
    names = 'net.minecraft.client.main.Main|net.minecraft.server|devlaunch.Main|BootstrapLauncher|minecraft_[0-9.]+_server.jar'
    if WINDOWS:
        found = subprocess.run(['powershell', '-NoProfile', '-Command', "Get-CimInstance Win32_Process -Filter \"Name like 'java%'\" | "
                                f"Where-Object {{ $_.CommandLine -match '{names}' }} | ForEach-Object {{ $_.ProcessId }}"], capture_output=True, text=True, check=True)
    else: found = subprocess.run(['pgrep', '-f', names], capture_output=True, text=True, check=False)
    return found.stdout.split()


def alone():
    """Minecraft は同時に 1 組だけ。ほかの起動（計測かもしれない）の邪魔をしない。"""
    running = others()
    if running: raise SystemExit(f"ほかの Minecraft が動いている（番号 {', '.join(running)}）。終わってから流す")


def eula():
    given = ROOT / 'run/eula.txt'
    raw = given.read_bytes() if given.is_file() else b''
    text = raw.decode('utf-16' if raw[:2] in (b'\xff\xfe', b'\xfe\xff') else 'utf-8', 'replace')
    if 'eula=true' not in text.replace(' ', ''): raise SystemExit('Minecraft の使用許諾（https://aka.ms/MinecraftEULA）に同意していれば、run/eula.txt に eula=true と書いてから流す')


# ---------------------------------------------------------------- 起動

class Game:
    """起こした物。gradle から起こした Minecraft は、印を付けて、その印のあるものだけを止める。"""
    def __init__(self, name, command, cwd):
        self.log = RUN / f'{name}.log'
        self.mark = None
        self.out = open(self.log, 'wb')
        self.process = subprocess.Popen(command, cwd=cwd, stdout=self.out, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL)
        self.seen = 0

    def text(self): return self.log.read_bytes()[self.seen:].decode('utf-8', 'replace')
    def forget(self): self.seen = self.log.stat().st_size
    def alive(self): return self.process.poll() is None

    def stop(self):
        if self.alive() and self.mark: kill_marked(self.mark)
        elif self.alive(): self.process.kill()
        try: self.process.wait(60)
        except subprocess.TimeoutExpired: self.process.kill()
        self.out.close()


def kill_marked(mark):
    if WINDOWS:
        subprocess.run(['powershell', '-NoProfile', '-Command', "Get-CimInstance Win32_Process -Filter \"Name like 'java%'\" | "
                        f"Where-Object {{ $_.CommandLine -like '*{mark}*' }} | ForEach-Object {{ Stop-Process -Id $_.ProcessId -Force }}"], check=False)
    else: subprocess.run(['pkill', '-f', mark], check=False)


def gradle(name, *more):
    mark = 'join-' + secrets.token_hex(8)
    command = [str(ROOT / ('gradlew.bat' if WINDOWS else 'gradlew')), '--console=plain', *([] if MC == '1.21.1' else [f'-Pmc={MC}']), f'-PefMark={mark}', *more]
    game = Game(name, command, ROOT)
    game.mark = mark
    return game


def fresh(name):
    at = RUN / name
    shutil.rmtree(at / 'world', ignore_errors=True)
    at.mkdir(parents=True, exist_ok=True)
    return at


def properties(at):
    at.joinpath('server.properties').write_text('\n'.join([
        'server-ip=127.0.0.1', f'server-port={PORT}', 'online-mode=false', 'enforce-secure-profile=false', 'level-type=minecraft\\:flat',
        'generate-structures=false', 'gamemode=creative', 'difficulty=peaceful', 'spawn-protection=0', 'view-distance=6', 'pause-when-empty-seconds=0',
        'allow-flight=true', 'white-list=false', 'enable-rcon=true', f'rcon.port={RCON_PORT}', f'rcon.password={PASSWORD}', '']), 'utf-8')


def options(at):
    """最初の起動の案内を出さず、音を鳴らさない。"""
    at.mkdir(parents=True, exist_ok=True)
    at.joinpath('options.txt').write_text('onboardAccessibility:false\nskipMultiplayerWarning:true\njoinedFirstServer:true\npauseOnLostFocus:false\n'
                                          'soundCategory_master:0.0\ntutorialStep:none\nrenderDistance:6\nmaxFps:60\n', 'utf-8')


def vanilla_server():
    at = fresh('vanillaServer')
    properties(at)
    eula()
    at.joinpath('eula.txt').write_text('eula=true\n', 'utf-8')
    return Game('vanillaServer', [java(), '-Xmx1G', '-jar', str(NFRT / f'artifacts/minecraft_{MC}_server.jar'), '--nogui'], at)


def library(entry):
    """素の Minecraft の部品 1 つ。Gradle の置き場所に無ければ、公式の場所から取り、一覧の SHA-1 と照らす。"""
    group, artifact, version = entry['name'].split(':')[:3]
    given = entry['downloads']['artifact']
    name = given['path'].rsplit('/', 1)[1]
    found = sorted((CACHES / 'modules-2/files-2.1' / group / artifact / version).glob(f'*/{name}'))
    if found: return found[0]
    at = RUN / 'libraries' / name
    if not at.is_file():
        data = urllib.request.urlopen(given['url'], timeout=30).read()
        if hashlib.sha1(data).hexdigest() != given['sha1']: raise SystemExit(f'SHA-1 が一覧と違う: {name}')
        at.parent.mkdir(parents=True, exist_ok=True)
        at.write_bytes(data)
    return at


def vanilla_client():
    at = RUN / 'vanillaClient'
    options(at)
    here = 'windows' if WINDOWS else 'osx' if sys.platform == 'darwin' else 'linux'
    path = []
    for entry in MANIFEST['libraries']:
        rules = entry.get('rules')
        if rules:
            allowed = False
            for rule in rules:
                if rule.get('os', {}).get('name', here) == here: allowed = rule['action'] == 'allow'
            if not allowed: continue
        if not entry['name'].endswith(('-x86', '-arm64')): path.append(str(library(entry)))
    path.append(str(NFRT / f'artifacts/minecraft_{MC}_client.jar'))
    return Game('vanillaClient', [java(), '-Xmx2G', '-cp', os.pathsep.join(path), MANIFEST['mainClass'], '--username', 'Dev', '--version', MC, '--gameDir', str(at),
                                  '--assetsDir', str(NFRT / 'assets'), '--assetIndex', MANIFEST['assetIndex']['id'], '--accessToken', '0', '--versionType', 'release',
                                  '--quickPlayMultiplayer', f'127.0.0.1:{PORT}'], at)


def neo_server():
    properties(fresh('neoServer'))
    return gradle('neoServer', 'runPlainServer')


def mod_server():
    at = fresh('modServer')
    properties(at)
    pages = at / 'enderframelib/pages' # 本体はサンプルのページを持たないので、サーバーのフォルダーに置く
    pages.mkdir(parents=True, exist_ok=True)
    pages.joinpath('join.html').write_text('<p id="n">join</p>', 'utf-8')
    return gradle('modServer', 'runPackagedServer')


def neo_client(): options(RUN / 'neoClient'); return gradle('neoClient', 'runPlainClient', f'-PefServer=127.0.0.1:{PORT}')


def mod_client(*more): options(RUN / 'modClient'); return gradle('modClient', 'runMcworldClient', '-PefDir=joinRun/modClient', *more)


# ---------------------------------------------------------------- サーバーと話す

def rcon(line):
    """サーバーの命令を 1 つ流し、返事を返す。"""
    with socket.create_connection(('127.0.0.1', RCON_PORT), 5) as s:
        def send(kind, text):
            body = struct.pack('<ii', 1, kind) + text.encode() + b'\0\0'
            s.sendall(struct.pack('<i', len(body)) + body)
        def receive():
            def exactly(n):
                out = b''
                while len(out) < n:
                    part = s.recv(n - len(out))
                    if not part: raise ConnectionError('rcon')
                    out += part
                return out
            body = exactly(struct.unpack('<i', exactly(4))[0])
            return struct.unpack('<i', body[:4])[0], body[8:-2].decode('utf-8', 'replace')
        s.settimeout(10)
        send(3, PASSWORD)
        if receive()[0] != 1: raise SystemExit('rcon に入れない')
        send(2, line)
        return receive()[1]


def until(done, seconds):
    end = time.time() + seconds
    while time.time() < end:
        if done(): return True
        time.sleep(0.25)
    return False


def answers():
    try: rcon('list'); return True
    except OSError: return False


def start(make):
    if answers(): raise SystemExit(f'{RCON_PORT} 番をほかのサーバーが使っている')
    server = make()
    if not until(lambda: answers() or not server.alive(), 240) or not server.alive():
        server.stop()
        raise SystemExit(f'サーバーが起きない: {server.log}')
    for line in ('forceload add 0 0', 'setblock 0 -58 0 minecraft:diamond_block'): rcon(line)
    return server


def halt(server):
    try: rcon('stop')
    except OSError: pass
    if not until(lambda: not server.alive(), 60): print(f'[join] サーバーが止まらないので終わらせる: {server.log}')
    server.stop()


def inside(): return 'Dev' in rcon('list')
def left(server): return server.text().count('joined the game') == server.text().count('left the game')


# ---------------------------------------------------------------- 組

def checked(server, name):
    """この MOD のクライアントがスクリプト JoinCheck を流す。"""
    client = mod_client(*KUBEJS, f'-PefJvm=compat.check=join,compat.server=127.0.0.1:{PORT}')
    try:
        until(lambda: not client.alive(), 300)
        text = client.text()
        for line in text.splitlines():
            if '[compat]' in line and any(w in line for w in (' 合 ', ' 否 ', '止まった')): print('   ', line.split('[compat]', 1)[1].strip(), flush=True)
        told = text.count('this server does not have EnderFrameLib')
        say(told == 1, f'{name}: 送れない理由が、ログに 1 度だけ出る（{told} 回）')
        say('[compat] 終わり' in text and '[compat] 否' not in text, f'{name}: 入れて、クライアントだけの機能が動く')
        say('Dev joined the game' in server.text(), f'{name}: サーバーも、入ったと数える')
    finally: client.stop()


def refused(server, client, name, *reasons):
    try:
        until(lambda: 'Disconnecting' in server.text() or 'lost connection' in server.text() or 'Client disconnected' in client.text() or not client.alive(), 240)
        time.sleep(1)
        why = [line for line in client.text().splitlines() if 'disconnected with reason' in line or 'NetworkRegistry' in line]
        print('    クライアント:', (why or ['（理由が無い）'])[-1][-400:], flush=True)
        say(not inside(), f'{name}: 入れない')
        say(any(reason in client.text() for reason in reasons), f'{name}: 理由が出る')
    finally: client.stop()


def to_vanilla(server): checked(server, '素の Minecraft のサーバーへ')
def to_neo(server): checked(server, 'MOD の無い NeoForge のサーバーへ')


def without_the_mod(client, name):
    """この MOD の無いクライアントが、入れたサーバーで遊べる。"""
    try:
        say(until(lambda: inside() or not client.alive(), 240) and inside(), f'{name}: 入れる')
        time.sleep(5)
        say(inside(), f'{name}: 5 秒たっても切断されない')
        opened = rcon('ef open @a pages:join') + rcon('ef hud set @a pages:join')
        say("Opened UI 'pages:join'" in opened and "Set HUD 'pages:join'" in opened, f'{name}: ページを開く命令が通る（{opened.strip()}）')
        time.sleep(3)
        say(inside(), f'{name}: ページを開く命令が来ても切断されない')
    finally: client.stop()


def from_vanilla(server): without_the_mod(vanilla_client(), '素の Minecraft のクライアントから')
def from_neo(server): without_the_mod(neo_client(), 'MOD の無い NeoForge のクライアントから')


def tools_to_mod(server):
    """プレイヤーだけのサーバーに、ページを作る人が DevTools を入れたまま入れる。"""
    client = mod_client(f'-PefJvm=compat.check=join,compat.tools=true,compat.server=127.0.0.1:{PORT}')
    try:
        until(lambda: '[compat] 合 サーバーに' in client.text() or not client.alive(), 240)
        rcon('ef open @a pages:join')
        until(lambda: not client.alive(), 120)
        text = client.text()
        for line in text.splitlines():
            if '[compat]' in line and any(w in line for w in (' 合 ', ' 否 ', '止まった')): print('   ', line.split('[compat]', 1)[1].strip(), flush=True)
        say('in-game profile' in text and 'engine ' in text, 'DevTools を入れたクライアントから: /ef dev profile が表を出す')
        say('[compat] 終わり' in text and '[compat] 否' not in text, 'DevTools を入れたクライアントから: 本体だけのサーバーに入れて、クライアントのツールが動く')
    finally: client.stop()


def ask_as_ai(game, *tools):
    """配布の DevTools の JAR を、AI のツールと同じに動かし、ツールごとの（失敗か, 文）を返す。"""
    jar, = (game / 'mods').glob('enderframelib_devtools*.jar')
    lines = [{'method': 'initialize', 'params': {'protocolVersion': '2025-06-18'}}] + [{'method': 'tools/call', 'params': {'name': t}} for t in tools]
    run = subprocess.run([java(), '-jar', str(jar), '--game', str(game)], input=''.join(json.dumps({'jsonrpc': '2.0', 'id': n, **line}) + '\n' for n, line in enumerate(lines)),
                         capture_output=True, text=True, encoding='utf-8', timeout=60, check=True)
    results = sorted((json.loads(line) for line in run.stdout.splitlines()), key=lambda answer: answer['id'])[1:]
    return [(r['result'].get('isError', False), r['result']['content'][0]['text']) for r in results]


def ai_refuses(server):
    """runPackagedClient はプレイヤーの起動と同じに振る舞うので、この PC のサーバーも、ほかの人のサーバーと同じに扱う。"""
    game = OUT / 'packagedRun/client'
    options(game)
    client = gradle('aiClient', 'runPackagedClient', '-PefDevtools', '-PefAi', f'-PefServer=127.0.0.1:{PORT}')
    try:
        link = game / 'enderframelib/ai-link.properties'
        link.unlink(missing_ok=True) # 前に落ちた起動の残り
        say(until(lambda: link.is_file() and inside() or not client.alive(), 240) and client.alive(), 'AI のツール: 起動の引数でつなげるようになり、サーバーに入れる')
        time.sleep(2)
        names = [t['name'] for t in json.loads((ROOT / 'src/devtools/resources/assets/enderframelib_devtools/mcp/tools.json').read_text('utf-8'))['tools'] if t['name'] != 'guide']
        given = ask_as_ai(game, *names)
        print('   ', given[0][1], flush=True)
        say(len(given) == len(names) and all(wrong and 'do not work on servers' in text for wrong, text in given), f'AI のツール: ほかの人のサーバーでは、{len(names)} 個とも断る')
        say(not ask_as_ai(game, 'guide')[0][0], 'AI のツール: 手引きだけは、サーバーでも読める（ゲームには頼まない）')
        rcon('kick Dev')
        say(until(lambda: not ask_as_ai(game, 'pages')[0][0], 20), 'AI のツール: サーバーを出ると動く')
        print('   ', ask_as_ai(game, 'pages')[0][1].splitlines()[0], flush=True)
    finally: client.stop()


def version(server): refused(server, mod_client('-Pmod_version=9.9.9', f'-PefJvm=compat.check=join,compat.server=127.0.0.1:{PORT}'), '版の違う EnderFrameLib から', '9.9.9')


SERVERS = {'to-vanilla': vanilla_server, 'to-neo': neo_server, 'from-vanilla': mod_server, 'from-neo': mod_server, 'version': mod_server, 'tools-to-mod': mod_server, 'ai-refuses': mod_server}
RUN.mkdir(parents=True, exist_ok=True)
for make in dict.fromkeys(SERVERS[case] for case in CASES): # 同じサーバーを使う組は、続けて流す
    alone()
    server = start(make)
    try:
        for case in (c for c in CASES if SERVERS[c] is make):
            print(f'[join] == {MC} {case}', flush=True)
            server.forget()
            globals()[case.replace('-', '_')](server)
            if not until(lambda: left(server), 60): say(False, f'{case}: 止めたクライアントが、サーバーから出ない') # 遅れて届く切断の行を、次の組が自分のものと取り違えない
    finally: halt(server)
print(f'[join] 終わり: 否 {len(bad)}')
sys.exit(1 if bad else 0)
