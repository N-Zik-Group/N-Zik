"""Render compact flat badges from the same fields used by the static site."""

from html import escape


def text_width(text):
    # Approximate Verdana advances at 11px, with SVG textLength for fallback fonts.
    narrow = "ijlI.,: '"
    wide = "MWmw@"
    return sum(3 if c in narrow else 10 if c in wide else 4 if c in "ft()/r" else
               7 if c.isupper() or c.isdigit() else 6 for c in text)


def badge(label, value, stack=False):
    left = text_width(label) + 10
    right = text_width(value) + 10
    width = left + right
    title = escape(f"{label}: {value}")
    color = "#6f42c1" if stack else "#0665c6"

    def part(text, x, length):
        return (f'<text x="{x:g}" y="14" textLength="{length - 10}" '
                f'lengthAdjust="spacingAndGlyphs">{escape(text)}</text>')

    return f"""<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="20" role="img" aria-label="{title}">
  <title>{title}</title>
  <linearGradient id="gloss" x2="0" y2="100%">
    <stop stop-color="#fff" stop-opacity=".12"/>
    <stop offset="1" stop-opacity=".08"/>
  </linearGradient>
  <clipPath id="round"><rect width="{width}" height="20" rx="3"/></clipPath>
  <g clip-path="url(#round)">
    <path fill="#555" d="M0 0h{left}v20H0z"/>
    <path fill="{color}" d="M{left} 0h{right}v20H{left}z"/>
    <rect width="{width}" height="20" fill="url(#gloss)"/>
  </g>
  <g fill="#fff" font-family="Verdana, DejaVu Sans, sans-serif" font-size="11" text-anchor="middle">
    {part(label, left / 2, left)}
    {part(value, left + right / 2, right)}
  </g>
</svg>
"""


def minimum(data):
    api = f"API {data['minSdk']}"
    return f"Android {data['android']} ({api})" if data["android"] else f"Android {api}"


def maximum(data):
    return "None declared" if data["maxSdk"] is None else str(data["maxSdk"])


def render(snapshot):
    def stack(items, label="Stack"):
        return badge(label, " · ".join(items), True)

    mobile = snapshot["mobile"]
    desktop = snapshot["desktop"]
    website = snapshot["website"]
    themes = snapshot["themes"]
    workspace = snapshot["workspace"]
    github = snapshot["organization"]
    badges = {
        "mobile-stack": stack(mobile["main"]["stack"], "Android stack"),
        "desktop-platforms": badge("Desktop", desktop["platforms"]),
        "desktop-phone": badge("Requires", f"Paired {desktop['phone']} phone"),
        "desktop-audio": badge("Linux audio", f"System {desktop['linuxPlayer']} or {desktop['bundledPackage']}"),
        "desktop-jdk": badge("Build", f"JDK {desktop['jdk']}"),
        "desktop-stack": stack(desktop["stack"], "Desktop stack"),
        "workspace-node": badge("Node.js", f"{workspace['nodeMinimum']}+"),
        "workspace-tools": badge("Requires", " · ".join(workspace["tools"])),
        "workspace-stack": stack(workspace["stack"]),
        "website-hosting": badge("Hosting", website["hosting"]),
        "website-build": badge("Build", website["build"]),
        "website-stack": stack(website["stack"]),
        "theme-format": badge("Format", themes["format"], True),
        "theme-checks": stack(themes["checks"], "Checks"),
        "github-runner": badge("Runner", github["runner"]),
        "github-actions": badge("Automation", github["automation"], True),
        "github-scripts": badge("Scripts", github["scripts"], True),
    }
    for source in ("release", "main"):
        data = mobile[source]
        label = "Release " + data["tag"] if source == "release" else "Source (main)"
        badges[f"mobile-{source}"] = badge(label, "Min. " + minimum(data))
        badges[f"mobile-{source}-target"] = badge(source.title() + " target", f"API {data['targetSdk']}")
        badges[f"mobile-{source}-max"] = badge(source.title() + " max API", maximum(data))
    for module, data in snapshot["libraries"].items():
        badges[module + "-min"] = badge("Minimum", minimum(data))
        sdk = str(data["compileSdk"])
        if data.get("compileSdkMinor"):
            sdk += "." + str(data["compileSdkMinor"])
        badges[module + "-compile"] = badge("Compile SDK", sdk)
        badges[module + "-max"] = badge("Maximum API", maximum(data))
        badges[module + "-stack"] = stack(data["stack"])
    for version, limits in themes["formats"].items():
        suffix = "-" + str(limits["maximum"]) if "maximum" in limits else "+"
        badges["theme-" + version] = badge(version.upper(), f"N-Zik codes {limits['minimum']}{suffix}")
    return badges
