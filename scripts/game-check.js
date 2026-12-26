// Starts the game with Rool Client in a throw-away instance, lets the built-in self-test run, and prints what it logged.
//   npm run check:game                      the HUD / menu / cape test
//   npm run check:game -- --cosmetics --sets  wears every outfit of server/data/models: walking, sneaking, dancing, in the menu (--menu: only the menu)
//   npm run check:game -- --cosmetics       picks a cape, wings and a hat through a local cosmetics server
// Needs: npm run build, npm run build:client, and one instance that already has Fabric API in its mods folder
// (start a Rool Client profile once from the launcher, then pass its folder with --dir, default: the first profile).
// Pictures land in <instance>/screenshots.
const fs = require('fs');
const os = require('os');
const path = require('path');
const { spawn } = require('child_process');
const { Launcher } = require('../dist/launcher.js');

const args = process.argv.slice(2);
const flag = (name) => {
  const i = args.indexOf('--' + name);
  return i >= 0 ? args[i + 1] : undefined;
};
const cosmetics = args.includes('--cosmetics');
const mcVersion = flag('mc') || '26.3'; // the Minecraft version to test (its own jar is used)
const root = path.join(os.homedir(), '.rool-launcher');
const instances = path.join(root, 'minecraft', 'instances');
const dir = flag('dir') || path.join(instances, (fs.existsSync(instances) && fs.readdirSync(instances)[0]) || 'none');
const mods = path.join(dir, 'mods');
if (!fs.existsSync(mods) || !fs.readdirSync(mods).some((f) => /^fabric-api/.test(f))) {
  console.error('No instance with Fabric API found in ' + dir + '. Start a Rool Client profile once from the launcher, or pass --dir <instance folder>.');
  process.exit(1);
}
const jarFile = path.join(__dirname, '..', 'client', 'rool-client-mc' + mcVersion + '.jar');
fs.copyFileSync(fs.existsSync(jarFile) ? jarFile : path.join(__dirname, '..', 'client', 'rool-client.jar'), path.join(mods, 'rool-client.jar'));

async function main() {
  let jvm = (args.includes('--wardrobe') ? '-Droolclient.wardrobetest=true' : args.includes('--cosmenu') ? '-Droolclient.cosmenutest=true' : args.includes('--search') ? '-Droolclient.searchtest=true' : '-Droolclient.capetest=CapeWorld') + (args.includes('--freelook') ? ' -Droolclient.freelooktest=true' : '') + (args.includes('--settings') ? ' -Droolclient.settingstest=true' : '');
  if (flag('jvm')) jvm += ' ' + flag('jvm');
  let server = null;
  if (cosmetics) {
    // A private cosmetics server on a free port.
    const data = fs.mkdtempSync(path.join(os.tmpdir(), 'rool-gametest-'));
    process.env.DATA_DIR = data;
    // models made in Blockbench for the check
    const fixtures = path.join(__dirname, '..', 'test', 'fixtures');
    fs.mkdirSync(path.join(data, 'models'), { recursive: true });
    for (const f of fs.existsSync(fixtures) ? fs.readdirSync(fixtures) : []) if (f.endsWith('.bbmodel')) fs.copyFileSync(path.join(fixtures, f), path.join(data, 'models', f));
    if (args.includes('--sets')) for (const d of ['models', 'emotes']) if (fs.existsSync(path.join(path.resolve(flag('server') || path.join(__dirname, '..', 'server')), 'data', d))) fs.cpSync(path.join(path.resolve(flag('server') || path.join(__dirname, '..', 'server')), 'data', d), path.join(data, d), { recursive: true });
    // announce a newer client so the About page shows the update notice
    fs.writeFileSync(path.join(data, 'updates.json'), JSON.stringify({ launcher: { version: '0.1.0' }, client: { version: '9.9.9' } }));
    server = require(path.resolve(flag('server') || path.join(__dirname, '..', 'server'), 'index.js')).server;
    await new Promise((r) => server.listen(0, '127.0.0.1', r));
    const base = 'http://127.0.0.1:' + server.address().port;
    jvm += (args.includes('--cosmenu') ? '' : args.includes('--sets') ? ' -Droolclient.settest=' + (args.includes('--menu') ? 'menu' : 'true') : ' -Droolclient.cosmetictest=true') + ` -Drool.cosmetics=${base}`;
  }
  const lines = [];
  const launcher = new Launcher(path.join(root, 'minecraft'), {
    progress() {},
    log: (x) => {
      if (/Rool Client|Cosmetic test|Cape test|Mixin/i.test(x) && !/oshi|Win32|authlib|Realms|JWT/.test(x)) lines.push(x.replace(/<[^>]+>/g, '').trim());
    },
    status: (s, info) => {
      if (s === 'running') setTimeout(() => launcher.kill(), 150000);
      if (s === 'idle') {
        console.log(lines.filter(Boolean).slice(-40).join('\n'));
        console.log('exit', JSON.stringify(info), '- pictures in', path.join(dir, 'screenshots'));
        if (server) server.close();
        process.exit(0);
      }
    },
  });
  launcher.play({ versionId: mcVersion, loader: 'fabric', gameDir: dir, username: 'Player', ramMin: 512, ramMax: Number(flag('ram')) || 3072, javaPath: '', jvmArgs: jvm });
}
main().catch((e) => {
  console.error(e);
  process.exit(1);
});
