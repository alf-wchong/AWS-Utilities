# Voicer

A desktop text-to-speech player for **Amazon Polly**. Paste text, add SSML with one click,
pick an engine, language and voice, and play the result with real playback controls.
Every file is saved to S3 so you can replay it later without paying for synthesis again.

Voicer runs on Windows and Linux, including Fedora on WSL2 with WSLg.

## Features

- **SSML editor** with syntax colouring, line numbers and live validation.
- **SSML tag buttons** that wrap the selected text. Buttons the selected engine doesn't support are greyed out.
- **Engine → Language → Voice** dropdowns, built from Polly's voice list at startup
  (File › Refresh voices to reload). The list is also saved to `~/.voicer/voices.json` for offline starts.
- **Character counter** against Polly's 3,000-character limit (SSML tags aren't billed and aren't counted).
  Past 3,000 a pop-up offers **Truncate to 3,000** or **Keep it all (long job)**, which runs a background
  Polly task for up to 100,000 characters.
- **Cost estimate** before you generate (prices are editable in Settings).
- **Player** with back/forward 5 s, a Play/Pause button, speed from 0.5× to 3×, a seek bar and optional A–B looping. Looping starts off for each clip.
- **Transcript**: highlights the sentence being read. Click a sentence to jump to it.
- **Library**: search and replay the MP3s in your S3 prefix, or **Load SSML** to edit and regenerate.
- **Local cache** so replays don't download again (size limit in Settings).
- **S3 location** of the current file, with a Copy button.

## File names

`<Page>+<Section>.mp3`

- Whitespace becomes `_`.
- A `+` typed inside page or section becomes `-`, so the only `+` is the separator.
- `/ \ ? # % * : " < > |` are removed. Each part is capped at 100 characters.
- Page only: `Page.mp3`. Section only: `+Section.mp3`. Both empty: `untitled_YYYYMMDD-HHMM.mp3`.

Example: Page `AWS Polly Guide`, Section `SSML Tags + Limits` →
`AWS_Polly_Guide+SSML_Tags_-_Limits.mp3`

Each MP3 gets a sidecar `<name>.json` next to it in S3, holding the SSML, voice and sentence timings.

## Requirements

- Java 24 or later. Java 25 is recommended for building and running Voicer. The
  build uses JavaFX 26.0.2 and RichTextFX 0.11.7.
- Maven for building from source.
- An AWS profile with access to Amazon Polly and an S3 bucket for audio and
  transcript metadata.

### Fedora 44 on WSL2

Enable WSLg and have the Fedora ALSA PulseAudio plugin available. It lets JavaFX
send audio through the WSLg PulseAudio socket.

```bash
sudo dnf install java-25-openjdk-devel maven gtk3 alsa-plugins-pulseaudio
```

If you already have a suitable JDK and Maven, you can use those. JavaFX MP3 playback
also needs compatible FFmpeg shared libraries. The tested Fedora 44 configuration
uses FFmpeg 8.1 libraries from RPM Fusion, including `libavcodec.so.62`.

### AWS

Voicer uses your normal AWS CLI configuration in `~/.aws`. The profile's region is used unless you set a region in Settings.

1. Create a bucket (once):
   ```bash
   aws s3 mb s3://YOUR-BUCKET
   ```
2. Give your user or role the permissions in [`iam-policy.json`](iam-policy.json) (replace `YOUR-BUCKET`).
3. For an SSO profile, sign in first: `aws sso login --profile <name>`.

## Build and run

From the Voicer directory containing `pom.xml`:

```text
mvn clean package
```

The shaded JAR is `target/voicer-1.0.0.jar`. Build on the target operating system
because Maven selects JavaFX native libraries for the build platform. Use a
Windows-built JAR for Windows and a Linux-built JAR for Fedora.

**Windows**

```powershell
java -jar target/voicer-1.0.0.jar
```

**Fedora on WSL2**

```bash
./voicer-wslg.sh
```
> assuming `chmod +x voicer-wslg.sh` has already been done to allow the script to be executed.

The launcher uses the JAR under `target/` next to the script. It sets the
PulseAudio socket and a temporary ALSA configuration for Voicer's process. If
you keep the JAR elsewhere, pass its path:

```bash
./voicer-wslg.sh /path/to/voicer-1.0.0.jar
```

### Distribute the runnable JAR without the project

Distribute the JAR for the recipient's platform and include `LICENSE` and
`NOTICE`. For Fedora on WSL2, ship `voicer-wslg.sh` alongside the JAR. Update the
launcher's default JAR path so it resolves beside the script without a `target/`
directory. For example, if you keep the original JAR filename, use this line:

```bash
voicer_jar=${1:-"$script_dir/voicer-1.0.0.jar"}
```

If you rename the JAR, use its distributed filename on that line. The launcher
still accepts an explicit JAR path.

## Settings

**File › Settings** (Ctrl+,). Saved to `~/.voicer/config.properties`:

| Key | Meaning | Default |
|---|---|---|
| `aws.profile` | AWS CLI profile | `default` |
| `aws.region` | Default region; blank uses the profile's region | blank |
| `polly.region` | Region for Polly; blank uses the default region. Some regions (e.g. us-east-2) offer only Standard voices | blank |
| `s3.region` | Region for S3; blank uses the default region | blank |
| `s3.bucket` | Bucket for MP3s (required) | blank |
| `s3.prefix` | Key prefix | `voicer/` |
| `s3.onExisting` | `ASK`, `TIMESTAMP` or `OVERWRITE` | `ASK` |
| `default.engine` / `default.language` / `default.voice` | Initial voice selection | `neural` / `en-US` / `Joanna` |
| `audio.sampleRate` | MP3 sample rate in Hz | `24000` |
| `cache.dir` / `cache.maxMb` | Local cache | `~/.voicer/cache` / `500` |
| `price.<engine>` | USD per 1M characters, for the estimate | Polly list prices at time of writing |

The default audio cache is `~/.voicer/cache/`. Voicer writes application logs to
`~/.voicer/voicer0.log` and rotates older logs.

## Keyboard shortcuts

| Key | Action |
|---|---|
| Space | Play / Pause |
| ← / → | Back / forward 5 s |
| [ / ] | Slower / faster |
| Ctrl+Enter | Generate |
| Ctrl+, | Settings |

While typing in the editor or a text field, use Ctrl+Space, Ctrl+←/→ and Ctrl+[/] instead.

## Notes

- **SSML support per engine** changes over time. The table lives in
  `src/main/java/io/github/alfwchong/voicer/ssml/SsmlTag.java`. Check the
  [Polly docs](https://docs.aws.amazon.com/polly/latest/dg/supportedtags.html) and edit the engine letters if needed.
- **Long jobs** write to `<prefix>.voicer-tmp/` first, then Voicer renames the file to its final name.
- **Sentence timings** use a separate Polly request for speech marks, which may add to the cost. If an engine or voice doesn't
  support them, the audio still works without highlighting.
- **Prices** in the estimate are defaults. Check [Polly pricing](https://aws.amazon.com/polly/pricing/).

## App icon

The window icon comes from `src/main/resources/icons/voicer-<size>.png` (16 to 256 px).
Replace those PNGs with your own and run `mvn clean package` again.

## License

MIT. See [LICENSE](LICENSE) and [NOTICE](NOTICE).

