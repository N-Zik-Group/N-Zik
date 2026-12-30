const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const path = require('node:path');
const { test } = require('node:test');
const vm = require('node:vm');

const source = file => readFileSync(path.join(__dirname, '..', file), 'utf8').replaceAll('\r\n', '\n');
const workflow = file => source('workflows/' + file);
const canonical = 'N-Zik-Group/N-Zik';
const main = { repository: canonical, ref: 'refs/heads/main', event_name: 'workflow_dispatch' };
const stable = 'build-all-flavors-weekly.yml';
const signing = [stable, 'build-beta-flavor.yaml', 'build-dev.yml', 'build-test.yaml'];

function jobs(text) {
  const [, body] = text.split('\njobs:\n');
  const sections = body.split(/^  ([\w-]+):\n/m);
  const result = {};
  for (let index = 1; index < sections.length; index += 2) {
    result[sections[index]] = sections[index + 1];
  }
  return result;
}

// These guards use only property reads, comparisons and boolean operators shared with JS.
function allows(job, github, needs = {}) {
  const [, folded, single] = job.match(/^    if: (?:>-\n((?:      [^\n]+\n)+)|([^\n]+))/m);
  return vm.runInNewContext('Boolean(' + (folded || single) + ')', { github, needs });
}

function grants(job) {
  const block = job.match(/^    permissions:\n((?:      [^\n]+\n)+)/m)?.[1] || '';
  return block.trim().split('\n').map(line => line.trim()).filter(Boolean).sort();
}

test('signing workflows admit only the canonical main branch and start with no token grants', () => {
  for (const file of signing) {
    const text = workflow(file);
    const all = jobs(text);
    const entry = all['check-author'] || all.versioning;
    assert.equal(allows(entry, main), true, file);
    assert.equal(allows(entry, { ...main, repository: 'fork/N-Zik' }), false, file);
    assert.equal(allows(entry, { ...main, ref: 'refs/heads/topic' }), false, file);
    assert.match(text, /^permissions: \{\}$/m);
    assert.doesNotMatch(text, /actions\/cache@|cache:\s*['"]?gradle|setup-gradle@/);
    for (const [name, job] of Object.entries(all)) {
      let expected = [];
      if (job.includes('actions/checkout@')) {
        expected = ['contents: read'];
        assert.match(job, /persist-credentials: false/);
      }
      if (['upload-to-release', 'cleanup-old-dev-releases'].includes(name)) expected = ['contents: write'];
      if (file === stable && name === 'refresh-stats') expected = ['contents: write'];
      if (['comment-beta-issues', 'comment-dev-issues', 'close-issues'].includes(name)) expected = ['issues: write'];
      assert.deepEqual(grants(job), expected, file + '/' + name);
      if (name !== 'sign-apks') assert.doesNotMatch(job, /secrets\.RELEASE_KEY/);
      if (job.includes('./gradlew')) assert.match(job, /--no-build-cache/);
    }
    assert.doesNotMatch(all['sign-apks'], /actions\/checkout@|\.\/gradlew/);
    assert.match(all['sign-apks'], /(?:artifact-ids|pattern|name): (?:>-|unsigned-)/);
  }
});

test('only a complete canonical stable publication calls stats, with no inherited secrets', () => {
  const text = workflow(stable);
  const all = jobs(text);
  const refresh = all['refresh-stats'];
  const prerequisites = ['upload-to-release', 'close-issues', 'notify-discord'];
  assert.deepEqual(refresh.match(/^    needs: \[([^\]]+)\]$/m)[1].split(', '), prerequisites);
  for (const name of ['close-issues', 'notify-discord']) {
    assert.match(all[name], /needs: \[upload-to-release, versioning\]/);
  }
  assert.equal((text.match(/uses: \.\/\.github\/workflows\/metrics\.yml$/gm) || []).length, 1);
  assert.match(refresh, /^    uses: \.\/\.github\/workflows\/metrics\.yml$/m);
  assert.doesNotMatch(refresh, /secrets:|with:|continue-on-error|always\(/);
  assert.deepEqual(grants(refresh), ['contents: write']);

  const needs = Object.fromEntries(prerequisites.map(name => [name, { result: 'success' }]));
  for (const event_name of ['schedule', 'workflow_dispatch']) {
    const github = { ...main, event_name };
    assert.equal(allows(refresh, github, needs), true);
    assert.equal(allows(refresh, { ...github, repository: 'fork/N-Zik' }, needs), false);
    assert.equal(allows(refresh, { ...github, ref: 'refs/heads/topic' }, needs), false);
    for (const name of prerequisites) {
      for (const result of ['skipped', 'failure', 'cancelled']) {
        assert.equal(allows(refresh, github, { ...needs, [name]: { result } }), false, name + '/' + result);
      }
    }
  }
  for (const event_name of ['pull_request', 'pull_request_target', 'push', 'release']) {
    assert.equal(allows(refresh, { ...main, event_name }, needs), false);
  }
});

test('stats accept published releases and manual or scheduled events, including the stable caller', () => {
  const card = jobs(workflow('metrics.yml'))['update-card'];
  const release = { ...main, ref: 'refs/tags/v1.0', event_name: 'release' };
  assert.equal(allows(card, { ...release, event: { action: 'published' } }), true);
  assert.equal(allows(card, { ...release, event: { action: 'created' } }), false);
  for (const event_name of ['schedule', 'workflow_dispatch']) {
    assert.equal(allows(card, { ...main, event_name }), true);
  }
  for (const event_name of ['pull_request', 'pull_request_target', 'push', 'workflow_run']) {
    assert.equal(allows(card, { ...main, event_name }), false);
  }
});

test('each stable variant uploads its verified APK and signs only those artifact IDs', () => {
  const all = jobs(workflow(stable));
  const action = source('actions/build-stable-flavor/action.yml');
  assert.match(all.versioning, /test "\$\(git rev-parse HEAD\)" = "\$GITHUB_SHA"/);
  assert.match(all.versioning, /echo "sha=\$GITHUB_SHA"/);
  assert.doesNotMatch(action, /actions\/cache@|restore-keys|setup-gradle@|^\s*cache:/m);
  assert.match(action, /GRADLE_USER_HOME: \$\{\{ runner\.temp \}\}\/stable-gradle/);
  assert.match(action, /--no-build-cache[\s\S]*verify_release\.py apk --sha "\$SOURCE_SHA" --variant "\$VARIANT"[\s\S]*id: upload/);
  assert.match(action, /value: \$\{\{ steps\.upload\.outputs\.artifact-id \}\}/);
  assert.match(action, /if-no-files-found: error/);
  assert.match(action, /name: unsigned-\$\{\{ inputs\.variant \}\}/);
  assert.match(action, /\/N-Zik-\$\{\{ inputs\.variant \}\}\.apk/);
  const sign = all['sign-apks'];
  const variants = ['release64', 'release32', 'minified64', 'minified32', 'foss'];
  for (const variant of variants) {
    const job = all['build-' + variant];
    assert.match(job, /needs: \[versioning, verify-version\]/);
    assert.match(job, /ref: \$\{\{ github\.sha \}\}/);
    assert.match(job, /submodules: true/);
    assert.match(job, /uses: \.\/\.github\/actions\/build-stable-flavor\s+id: flavor/);
    assert.ok(job.includes('variant: ' + variant));
    assert.ok(job.includes('gradle-task: assemble' + variant[0].toUpperCase() + variant.slice(1)));
    assert.match(job, /version-sha: \$\{\{ needs\.versioning\.outputs\.sha \}\}/);
    assert.match(job, /artifact-id: \$\{\{ steps\.flavor\.outputs\.artifact-id \}\}/);
    assert.ok(sign.includes('- build-' + variant));
    assert.ok(sign.includes('${{ needs.build-' + variant + '.outputs.artifact-id }}'));
  }
  assert.equal((sign.match(/\.outputs\.artifact-id/g) || []).length, variants.length);
  assert.match(sign, /test -s "N-Zik-\$variant\.apk"[\s\S]*uses: Tlaster\/android-sign@/);
  assert.match(all['upload-to-release'], /verify_release\.py tag[\s\S]*target_commitish: \$\{\{ github\.sha \}\}/);
});

test('beta and dev verify the source, sign only the two recorded artifacts and publish at that revision', () => {
  const action = source('actions/build-stable-flavor/action.yml');
  assert.match(action, /"\$VARIANT" == dev32 \|\| "\$VARIANT" == dev64/);
  assert.match(action, /"\$DEV_DATE" =~ \^\[0-9\]\{8\}\$[\s\S]*-PdevDate=\$DEV_DATE/);
  assert.match(action, /cp Updater\/changelogs\/dev\.txt "\$notes"/);
  assert.match(action, /cp "Updater\/changelogs\/\$VERSION_CODE\.txt" "\$notes"/);
  for (const [file, kind] of [['build-beta-flavor.yaml', 'beta'], ['build-dev.yml', 'dev']]) {
    const all = jobs(workflow(file));
    const signingJob = all['sign-apks'];
    const release = all['upload-to-release'];
    assert.match(all.versioning, /test "\$\(git rev-parse HEAD\)" = "\$GITHUB_SHA"/);
    assert.match(all.versioning, /sha: \$\{\{ steps\.downstream\.outputs\.sha \}\}/);
    assert.match(all.versioning, /echo "sha=\$GITHUB_SHA"/);
    assert.doesNotMatch(signingJob, /pattern:|\*\.apk\s*$/m);
    assert.match(signingJob, /artifact-ids: >-[\s\S]*\$\{#files\[@\]\} -eq 2/);
    assert.equal((signingJob.match(/needs\.build-\w+\.outputs\.artifact-id/g) || []).length, 2);
    for (const bits of [32, 64]) {
      const variant = kind + bits;
      const build = all['build-' + variant];
      assert.match(build, /ref: \$\{\{ github\.sha \}\}/);
      assert.match(build, /uses: \.\/\.github\/actions\/build-stable-flavor\s+id: flavor/);
      assert.ok(build.includes('variant: ' + variant));
      assert.ok(build.includes('gradle-task: assemble' + variant[0].toUpperCase() + variant.slice(1)));
      assert.match(build, /version-sha: \$\{\{ needs\.versioning\.outputs\.sha \}\}/);
      assert.match(build, /artifact-id: \$\{\{ steps\.flavor\.outputs\.artifact-id \}\}/);
      assert.equal(/dev-date: \$\{\{ needs\.build_time\.outputs\.date \}\}/.test(build), kind === 'dev');
      assert.ok(signingJob.includes('needs.build-' + variant + '.outputs.artifact-id'));
      const apk = 'N-Zik-' + variant + '.apk';
      assert.ok(signingJob.split('uses: Tlaster/android-sign@')[0].includes('test -s "' + apk + '"'));
      assert.ok(signingJob.includes('test -s "signed/' + apk + '"'));
      assert.ok(release.includes('release-artifacts/' + apk));
    }
    assert.match(signingJob, /artifact-id: \$\{\{ steps\.signed\.outputs\.artifact-id \}\}/);
    assert.match(release, /artifact-ids: \$\{\{ needs\.sign-apks\.outputs\.artifact-id \}\}/);
    assert.match(release, /fail_on_unmatched_files: true/);
    assert.match(release, /verify_release\.py tag[\s\S]*target_commitish: \$\{\{ github\.sha \}\}/);
    assert.equal(release.match(/RELEASE_TAG: (.+)/)[1], release.match(/tag_name: (.+)/)[1]);
  }
});

test('cache warming and housekeeping have read-only checkout tokens', () => {
  for (const file of ['cache-builder.yaml', 'house-keeper.yaml']) {
    const text = workflow(file);
    assert.match(text, /^permissions:\n  contents: read\n\njobs:/m);
    assert.doesNotMatch(text, /: write\s*$/m);
    for (const job of Object.values(jobs(text))) assert.match(job, /persist-credentials: false/);
  }
});

test('PR closure cannot run proto sync or clean a fork, unrelated PR or unmerged change', () => {
  const text = workflow('sync-metroproto.yml');
  const { 'sync-proto': sync, 'cleanup-branch': cleanup } = jobs(text);
  assert.match(text, /^permissions: \{\}$/m);
  assert.deepEqual(grants(sync), ['contents: write', 'pull-requests: write']);
  assert.deepEqual(grants(cleanup), ['contents: write']);
  assert.equal(allows(sync, main), true);
  assert.equal(allows(sync, { ...main, event_name: 'schedule' }), true);
  assert.equal(allows(sync, { ...main, ref: 'refs/heads/topic' }), false);
  assert.equal(allows(cleanup, main), false);
  const head = { ref: 'chore/metroproto-sync', repo: { full_name: canonical } };
  const closed = changes => ({
    ...main, event_name: 'pull_request',
    event: { pull_request: { merged: true, base: { ref: 'main' }, head, ...changes } },
  });
  assert.equal(allows(cleanup, closed({})), true);
  assert.equal(allows(sync, closed({})), false);
  for (const changes of [{ merged: false }, { head: { ...head, ref: 'topic' } },
    { base: { ref: 'topic' } }, { head: { ...head, repo: { full_name: 'fork/N-Zik' } } }]) {
    assert.equal(allows(cleanup, closed(changes)), false);
    assert.equal(allows(sync, closed(changes)), false);
  }
  assert.doesNotMatch(cleanup, /actions\/checkout@/);
  assert.match(cleanup, /EXPECTED_SHA: \$\{\{ github\.event\.pull_request\.head\.sha \}\}/);
  assert.match(cleanup, /git push --force-with-lease="\$ref:\$EXPECTED_SHA" origin ":\$ref"/);
});
