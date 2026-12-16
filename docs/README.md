# docs/

Documentation and image assets referenced from the README.

| File | Purpose |
|---|---|
| `how-it-works.png` | "How it works" flow diagram used in the README (2x resolution, compressed to about 120 KB) |
| `how-it-works.svg` | Vector source for the diagram above; edit the copy and re-export |

## Regenerating the flow diagram

```bash
node scripts/gen-how-it-works.mjs
```

Pure Node script (no third-party dependencies): builds the SVG from text, screenshots it to a 2x PNG with headless Chrome, then compresses the palette with Python + Pillow.
To change the copy, edit the `steps` array at the top of the script.

## Other documents

- [Install guide](./install.md)
- [Interaction flow & hierarchy](./interaction-flow.md)
- [Remote access to the TV (Tailscale / Lucky / frp)](./remote-access.md)
- [Device compatibility summary](./device-compat.md)
- [Adding questions with AI (LAN API)](./ai-api.md)
- [LAN API (OpenAPI / Swagger)](./api.html)
- [Home Assistant integration](./home-assistant.md)
- [Integration templates (Shortcuts / Telegram / n8n)](../integrations/README.md)
- [Analytics notes](./analytics.md)
- [Contributing guide](../CONTRIBUTING.md)
