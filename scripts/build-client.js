// Builds the Rool Client Fabric mod for every Minecraft version it supports and copies each jar next to the launcher as
// client/rool-client-mc<version>.jar (the 26.3 build also as client/rool-client.jar, the name older checkouts use).
// Needs a JDK 25 (and for 1.21.x a JDK 21) on the PATH.   npm run build:client            all versions
//                               npm run build:client -- 26.2    only that version
const { spawnSync } = require('child_process');
const fs = require('fs');
const path = require('path');

const project = path.join(__dirname, '..', 'client', 'rool-client');
const win = process.platform === 'win32';
const gradlew = path.join(project, win ? 'gradlew.bat' : 'gradlew');
const ALL = ['1.21.11', '1.21.10', '1.21.4', '1.21.1', '26.4', '26.3', '26.2', '26.1'];
const wanted = process.argv.slice(2).filter((a) => /^\d+(\.\d+)+$/.test(a));
const versions = wanted.length ? wanted : ALL;

for (const mc of versions) {
  if (!ALL.includes(mc)) throw new Error('No build for Minecraft ' + mc + '. Known: ' + ALL.join(', '));
  console.log('\n== Rool Client for Minecraft ' + mc);
  // On Windows the wrapper is run through the shell, so the path is quoted for spaces.
  const args = ['build', '-Pmc=' + mc, '--no-daemon'];
  const result = win ? spawnSync('"' + gradlew + '"', args, { cwd: project, stdio: 'inherit', shell: true }) : spawnSync(gradlew, args, { cwd: project, stdio: 'inherit' });
  if (result.status !== 0) process.exit(result.status ?? 1);
  const libs = path.join(project, 'build', 'mc' + mc, 'libs');
  const jar = fs.readdirSync(libs).find((f) => /^rool-client-mc[\d.]+-[\d.]+\.jar$/.test(f));
  if (!jar) throw new Error('The build finished but no jar was found in ' + libs);
  const out = path.join(__dirname, '..', 'client', 'rool-client-mc' + mc + '.jar');
  fs.copyFileSync(path.join(libs, jar), out);
  if (mc === '26.3') fs.copyFileSync(out, path.join(__dirname, '..', 'client', 'rool-client.jar'));
  console.log('Copied', jar, '->', path.relative(path.join(__dirname, '..'), out));
}
