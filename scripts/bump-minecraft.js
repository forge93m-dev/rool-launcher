// Moves Rool Client to another Minecraft version.
//   node scripts/bump-minecraft.js 26.4            looks up the Fabric versions and changes the files
//   node scripts/bump-minecraft.js 26.4 --dry      shows what would change, writes nothing
//   node scripts/bump-minecraft.js 26.4 --api 0.170.0+26.4 --loader 0.21.0   gives the versions yourself
// Afterwards: npm run build:client, then npm test, then run the in-game test (docs/DEVELOPING.md).
const fs = require('fs');
const path = require('path');

const root = path.join(__dirname, '..');
const args = process.argv.slice(2);
const mc = args.find((a) => /^\d+(\.\d+)+$/.test(a));
const flag = (name) => {
  const i = args.indexOf('--' + name);
  return i >= 0 ? args[i + 1] : undefined;
};
const dry = args.includes('--dry');
if (!mc) {
  console.error('Usage: node scripts/bump-minecraft.js <minecraft version> [--dry] [--api <fabric api version>] [--loader <fabric loader version>]');
  process.exit(1);
}

/** Replaces key=value in a Java properties text. Throws when the key is missing, so nothing is silently skipped. */
function setProperty(text, key, value) {
  const re = new RegExp('^' + key + '=.*$', 'm');
  if (!re.test(text)) throw new Error('gradle.properties has no ' + key);
  return text.replace(re, key + '=' + value);
}

/** The pattern the launcher uses to decide which versions Rool Client supports: 26.3 becomes /^26\.3(\.\d+)?$/ */
const supportPattern = (v) => '/^' + v.replace(/\./g, '\\.') + '(\\.\\d+)?$/';

async function lookup() {
  let api = flag('api');
  let loader = flag('loader');
  if (!api) {
    const url = 'https://api.modrinth.com/v2/project/fabric-api/version?loaders=' + encodeURIComponent('["fabric"]') + '&game_versions=' + encodeURIComponent(JSON.stringify([mc]));
    const list = await (await fetch(url, { headers: { 'User-Agent': 'rool-launcher-bump' } })).json();
    if (!Array.isArray(list) || !list.length) throw new Error('Fabric API has no release for ' + mc + ' yet. Wait for it, or pass --api.');
    api = list[0].version_number;
  }
  if (!loader) {
    const list = await (await fetch('https://meta.fabricmc.net/v2/versions/loader')).json();
    loader = (list.find((l) => l.stable) || list[0]).version;
  }
  return { api, loader };
}

(async () => {
  const { api, loader } = await lookup();
  const props = path.join(root, 'client', 'rool-client', 'gradle.properties');
  const roolclient = path.join(root, 'src', 'roolclient.ts');

  let p = fs.readFileSync(props, 'utf8');
  p = setProperty(p, 'minecraft_version', mc);
  p = setProperty(p, 'loader_version', loader);
  p = setProperty(p, 'fabric_api_version', api);

  let r = fs.readFileSync(roolclient, 'utf8');
  const re = /export const CLIENT_MC = .*;/;
  if (!re.test(r)) throw new Error('src/roolclient.ts has no CLIENT_MC line');
  r = r.replace(re, () => 'export const CLIENT_MC = ' + supportPattern(mc) + ';');

  console.log('Minecraft ' + mc + ', Fabric Loader ' + loader + ', Fabric API ' + api);
  if (dry) return console.log('Dry run: nothing written.');
  fs.writeFileSync(props, p);
  fs.writeFileSync(roolclient, r);
  console.log('Updated client/rool-client/gradle.properties and src/roolclient.ts.');
  console.log('Next: npm run build:client. Names change between Minecraft versions, so expect to fix some mixins; the compiler lists them.');
})().catch((e) => {
  console.error(e.message);
  process.exit(1);
});
