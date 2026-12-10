const warning = `> [!WARNING]
> <details>
>   <summary>Using N-Zik to access YouTube Music may violate YouTube's Terms of Service.</summary>
>   <p>Review <a href="https://www.youtube.com/t/terms">YouTube's Terms of Service</a> before using N-Zik with YouTube Music.</p>
> </details>
>
> YouTube Music is available in [supported countries and regions](https://support.google.com/youtubemusic/answer/6313540). If it is unavailable in your region, a [VPN or proxy](https://one.one.one.one/) in a supported region may help. [Changing your DNS](https://developers.cloudflare.com/1.1.1.1/setup/) may help with DNS-based blocking.`;

module.exports = async ({ github, repo, releaseId }) => {
  const id = Number(releaseId);
  if (!Number.isSafeInteger(id) || id <= 0) throw new Error('Expected a positive release ID');
  const { data: release } = await github.rest.repos.getRelease({ ...repo, release_id: id });
  const body = release.body?.trimEnd() ?? '';
  if (body.endsWith(warning)) return;
  await github.rest.repos.updateRelease({
    ...repo,
    release_id: id,
    body: [body, warning].filter(Boolean).join('\n\n'),
  });
};
