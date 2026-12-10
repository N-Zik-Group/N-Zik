const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { join } = require('node:path');
const test = require('node:test');
const appendWarning = require('../scripts/release_warning.cjs');
const readme = readFileSync(join(__dirname, '../../README.md'), 'utf8').replaceAll('\r\n', '\n');
const warning = readme.match(/^> \[!WARNING\]\n(?:(?:>[^\n]*\n?)+)/m)[0].trimEnd();
const repo = { owner: 'N-Zik-Group', repo: 'N-Zik' };

test('preserves generated notes and appends the README warning once, changing only the body', async () => {
  let body = 'Introduction\n\n## What\'s Changed\n- Generated notes\n';
  const calls = [];
  const github = { rest: { repos: {
    async getRelease(params) { assert.deepEqual(params, { ...repo, release_id: 42 }); return { data: { body } }; },
    async updateRelease(params) { calls.push(params); body = params.body; },
  } } };
  await appendWarning({ github, repo, releaseId: '42' });
  assert.deepEqual(calls, [{ ...repo, release_id: 42, body: `Introduction\n\n## What's Changed\n- Generated notes\n\n${warning}` }]);
  await appendWarning({ github, repo, releaseId: 42 });
  assert.equal(calls.length, 1);
});

test('propagates GitHub errors and rejects invalid release IDs', async () => {
  const failure = new Error('GitHub unavailable');
  const github = { rest: { repos: { async getRelease() { throw failure; } } } };
  await assert.rejects(appendWarning({ github, repo, releaseId: 42 }), failure);
  await assert.rejects(appendWarning({ github, repo, releaseId: '' }), /positive release ID/);
});
