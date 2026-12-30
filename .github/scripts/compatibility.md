# Compatibility badges

The [stats workflow](../workflows/metrics.yml) refreshes the [snapshot](../../assets/stats/compatibility.json) and [flat SVGs](../../assets/stats/badges/) together on release publication, manual runs and the two-hour schedule. The [stable build](../workflows/build-all-flavors-weekly.yml) publishes with `GITHUB_TOKEN`, so its release event cannot start a second workflow. On this repository's `main`, a scheduled or manual stable build calls the local stats workflow once the upload, issue handling and Discord notification all succeed. The refresh checks out `main` directly with `contents: write`. It receives no build artifacts or signing secrets.

If the refresh job fails, the stable run can turn red after the APKs have been published. To retry just the refresh, open **Actions > Update Project Stats and Chart > Run workflow** and select `main`. Leave the published release in place.

The workflow passes the same GitHub `releases/latest` response to the generator and the download card. Drafts, prereleases, missing tags, mismatched versions and incomplete inputs keep the previous version and compatibility values together. If validation fails, the previous card, snapshot and badges stay together while history and charts can still refresh. Rerun the workflow if the Mobile build, catalog, manifest, generator or stats workflow changed upstream during generation.

The release comes from the resolved Git tag commit. Mobile source comes from the checked-out main branch. Each other public repository is read at one resolved main commit. The generator treats build scripts, catalogs, schemas, indexes and workflows as data. The Linux architecture comes from the Flatpak build and must match its VLC archive and catalog URL. Desktop and Workspace keep their extra requirements in their respective `.github/requirements.json` files. Update those declarations when platform or onboarding requirements change.

## Local verification

Use Python 3.11 or later and Git in the Mobile checkout. Initialize the three modules. Place the Desktop, Theme Store and Website checkouts beside Mobile in N-Zik-Workspace and the public organization checkout at `../NZik-Folder/.github` relative to the workspace. CI uses public GitHub endpoints instead of those sibling paths.

Check the latest stable tag at [GitHub Releases](https://github.com/N-Zik-Group/N-Zik/releases/latest). With that tag available locally, run the following from the Mobile root.

```sh
python -B .github/scripts/compatibility.py --local-tag <stable-tag>
python -B -m unittest discover -s .github/tests -p 'test_compatibility.py' -v
git diff --check
```

Local mode trusts the supplied stable tag and reads the working trees. Review the JSON and SVGs together. Never edit generated values directly. If a refresh fails, fix the missing or changed declaration and rerun the workflow. The last complete publication stays available.

## Consumers

The site reads [compatibility.json](https://raw.githubusercontent.com/N-Zik-Group/N-Zik/main/assets/stats/compatibility.json) as text data. It shows links to the requirements when the snapshot is unavailable. README images use the same path with `badges/<name>.svg` in place of `compatibility.json`. Check [the release badge](https://raw.githubusercontent.com/N-Zik-Group/N-Zik/main/assets/stats/badges/mobile-release.svg), [the main badge](https://raw.githubusercontent.com/N-Zik-Group/N-Zik/main/assets/stats/badges/mobile-main.svg) and [the website](https://n-zik.vercel.app/) after publishing.
