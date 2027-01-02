 MARGIA (Music and Rhythm Generating Intelligent Agents)

Intelligent agents with limited intelligence that play music through MIDI and sharing information.

## Demo

[![MARGIA Drums Demo](https://img.youtube.com/vi/56HKEjrpDCI/0.jpg)](https://www.youtube.com/watch?v=56HKEjrpDCI "MARGIA Drums Demo")

## Tutorials

[![MARGIA Introduction and Tutorial](https://img.youtube.com/vi/Jy6h42OUiec/0.jpg)](https://youtu.be/Jy6h42OUiec "MARGIA Introduction and Tutorial")

>[!NOTE]
>Note that as of v2.3, the above tutorial is outdated. There are no longer 4 different mouse modes that you have to select from the toolbar. Instead, the modes have been consolidated. See Mouse controls below for more information.

## Installation and Compatibility

Latest releases may be downloaded from the [releases page](https://github.com/roachls/margia/releases)

### Windows
1. Download the file MARGIA-<version>.exe
2. Execute this file to install MARGIA
3. To use MARGIA with internal MIDI instruments, such as a DAW or standalone MIDI synth, see the instructions under Setup below.

### Mac

These instructions are incomplete because I haven't been able to test MARGIA on a Mac.

1. Download either the MARGIA-<version>-macOS-arm64.dmg file, or the MARGIA-<version>-macOS-x64.dmg file, depending on your architecture.
2. ?? 

### Linux

>[!NOTE]
>As of version 2.3, MARGIA does not fully support the Weyland graphics system, only X11. The program will run, but it will not display properly.

1. Download the file MARGIA-<version>_amd64.deb
2. `cd` to the directory where you downloaded the file
3. `sudo apt install .\MARGIA-<version>_amd64.deb`

## About MARGIA

MARGIA takes the ideas of swarming algorithms such as Conway's Game of Life and others, and applies them to music. A run of MARGIA consists of any number of agents or "musicians". Each Musician may be connected to other Musicians around them. An arrow between two Musicians indicates that one can "hear" the other.

Each Musician produces musical notes via the Java MIDI interface. The program will automatically detect any MIDI interfaces that you have and make them available.

The basic unit of time in MARGIA is the tick, which corresponds to a 16th-note in the current tempo. MARGIA is locked in to a 4/4 time signature.

### Musician rules

Each Musician has a pre-defined set of rules that tells it how to react to the notes that it "hears". MARGIA supports three tiers of rules:

1. **User-created YAML rules** stored in `~/.margia/rules/*.yaml`, which can be created, edited visually or graphically, imported/exported, and hot-reloaded live inside the built-in **Rule Editor**.
2. **Bundled YAML template rules** included inside the application JAR. Templates are read-only, but you can inspect them in the Rule Editor and use **Save As...** to create your own editable version.
3. **Built-in Java rules** compiled directly into MARGIA.

See the [Rule Editor & YAML Rules Guide](docs/RULE_EDITOR.md) for full details on creating custom rules, including all supported states, actions, and configurable UI properties.

### The Musician time cycle

When we talk about a Musician "hearing" other Musicians, what that means at a code level is that Musicians send messages to each other. The core message type is the MusicianMessage interface. The following are the currently-implemented messages:

- A **Chord** consists of 0 or more note numbers (a Chord with 0 notes is a rest), a velocity, and a length. The note numbers are MIDI notes from 0-127, where 0 is a C in the -2 octave, and 127 is a G8. Velocity is also from 0-127 and represents how "hard" the note is played; for many instruments this roughly translates to volume, although technically these are different concepts. The length is a positive integer that is how many ticks the note should last. A Musician cannot start another chord until that duration has elapsed; chord attempts during that time are ignored.
- A **ChangeKeyMessage** instructs receiving musicians to change to a specific key, represented by the name of that key. This key must exist in the current project's list of available keys.
- A **MuteMessage** instructs receiving musicians to mute themselves.
- An **UnmuteMessage** instructs receiving musicians to unmute themselves.
- A **ToggleMuteMessage** instructs receiving musicians to toggle their muting status, either from off to on, or from on to off.

Each Musician has a Queue of Messages received. When Musician A sends a message to Musician B, Musician B puts it in the queue at the top.

The global **Timing Model** setting is available under **Options → Music**. It selects one of two ways to process musician actions:

- **Tick-driven (existing)** (the default): On every 16th-note tick, musicians run sequentially in ID order. Each musician calculates its actions, then performs them; after every musician has submitted actions, the MIDI controller processes the batch. The separate calculation and action phases reduce, but do not eliminate, the effect of musician order: messages sent during the action phase are queued for a later tick.
- **Shared clock, independent musicians**: The same shared transport clock still determines ticks and global tempo, but each musician's calculation and action phases run on its own serial worker. Musicians in a phase can run concurrently, and the transport waits for that phase to finish before proceeding. This preserves the tick boundary and queued-message behavior while allowing musician work to run independently. It does not give musicians separate clocks or enable sub-tick scheduling; a slow musician can still delay the shared transport.

In either mode, on each 16th-note tick each musician performs these steps:

<ol>
	<li><b>Calculate phase</b>
		<ul>
			<li>The Musician takes the next message off its queue, applies its rules, and builds a list of actions to take.</li>
		</ul>
	</li>
	<li><b>Do action phase</b>. The Musician performs the actions calculated in the previous phase, in order.</li>
	<li><b>Musical actions</b>. After musicians have submitted their actions, the MIDI controller processes them.</li>
</ul>

#### Built-in rulesets and templates

MARGIA includes both compiled Java rulesets and bundled YAML templates (which can be cloned and customized via **Edit -> Rule Editor...** or the **Rules...** toolbar button):

<ul>
	<li><b>"random"</b> (Java). The Musician plays random notes. Optional parameters:
		<ul>
			<li><code>maxChordStringLength (int)</code>: the maximum number of chords to play in a row. Default is 5.</li>
			<li><code>chordSize (int)</code>: number of notes to play in a chord. Default is 1.</li>
			<li><code>restsBetweenChordStrings (int)</code>: number of ticks to rest before starting a new chord string. Default is 1.</li>
		</ul>
	</li>
	<li><b>"randomFlavor"</b> (Java / YAML). Just like Random except the chordSize is always 3.
		<ul>
			<li><code>flavor (enum)</code>: the "flavor" of chord to play. Default is MAJOR. Other options are MINOR, DIMINISHED, and AUGMENTED.</li>
		</ul>
	</li>
	<li><b>"statebased" / "StateBased Template" / "statebased2"</b> (Java / YAML): Musicians have a State that determines their behavior, and they switch states according to the value of a pseudo-random number calculated using the Musician's ID, the current tick number, and the last note the musician played.
		<ul>
			<li>States:
				<ul>
					<li>Direct-repeat: repeat the last note heard</li>
					<li>Up-4th / Up-3rd: repeat the last note heard, transposed up an interval</li>
					<li>Down-4th: repeat the last note heard, transposed down a 4th</li>
					<li>Increase velocity: repeat the last note heard, but with increased velocity</li>
					<li>Decrease velocity: repeat the last note heard, but with decreased velocity</li>
					<li>Double-speed: repeat the last note heard, but at half the length (no less than one tick)</li>
					<li>Half-speed: repeat the last note heard, but at double the length (no more than 16 ticks)</li>
				</ul>
			</li>
			<li>Options:
				<ul>
					<li><code>initialTickDelay (int)</code>: Wait this many ticks before playing anything. Default is 0.</li>
					<li><code>sequenceLength (int)</code>: Play this many notes before changing states. Default is 16.</li>
				</ul>
			</li>
		</ul>
	</li>
	<li><b>"chordbased"</b> (Java / YAML): Transitions between transposition states based on the normalized pitch classes of incoming chords.</li>
	<li><b>"repeat"</b> (Java / YAML): Repeats incoming chords after a configurable <code>sequenceLength</code> tick delay.</li>
	<li><b>"Crescendo Wave" &amp; "Simple Echo"</b> (Bundled YAML Templates): Ready-to-use templates demonstrating velocity swells and pitched echo delays.</li>
	<li><b>Receiver rule</b> (Java): special rule that listens for notes from an external MIDI controller (such as a keyboard) and plays them.</li>
</ul>

#### Settings

All session settings are stored in YAML format with a ".margia" extension. Rule-specific options can be configured directly in each Musician's Options panel in the UI, and custom rule definitions can be created or edited in the built-in [Rule Editor](docs/RULE_EDITOR.md).

*Note:* Usually the easiest way to create a .margia file is to run MARGIA, put in a few Musicians, and then save the file, at which point you can customize it using an editor.

*Global settings*

<ul>
	<li><code>randomSeed (long)</code>: the global seed used for all random-number generators. Used to allow for random-sounding playbacks that are actually deterministic. Default is 101.</li>
	<li>Music options
		<ul>
			<li><code>tempo (int)</code>: the tempo to play in beats-per-minute. Default is 60.</li>
			<li><code>tempoMinimum (int)</code>: the minimum tempo to allow if using an external MIDI controller to change it. Default is 30. This can be configured in the MIDI options panel when a tempo controller is mapped.</li>
			<li><code>tempoMaximum (int)</code>: the maximum tempo to allow if using an external MIDI controller to change it. Default is 120. This can be configured in the MIDI options panel when a tempo controller is mapped.</li>
			<li><code>maxQueueSize (int)</code>: the maximum number of MusicianMessages to allow a musician to have in its queue. Once the queue reaches this size, older messages will be replaced by newer messages. Used to prevent excessive memory usage. Default is 12.</li>
		</ul>
	</li>
	<li>MIDI options
		<ul>
			<li><code>usingExternalMidi (boolean)</code>: determine if the program will send to external MIDI devices. Default is false.</li>
			<li><code>sendingMidiTimecode (boolean)</code>: set this to true if you want MARGIA to act as the timing source for DAWs or external sequencers. Do NOT set both this and <code>usingExternalTiming</code> to true. Default is false.</li>
			<li><code>usingExternalTiming (boolean)</code>: set this to true to have MARGIA's timing and playback controlled by an external MIDI controller or DAW. Default is false. Setting this to true will cause all playback controls to be greyed out. <b>Important</b>: This is currently the only setting that requires a restart of MARGIA if you change it.</li>
			<li><code>tempoController (int, 0-127)</code>: set this to non-zero if you want to allow the tempo to be controlled by an external MIDI controller (such as a knob or fader). The number is the MIDI controller-number of the knob or fader to be used. Default is 0. This can also be configured in the MIDI options panel, where you can select the input device or use Learn to detect its controller number.</li>
			<li><code>tempoControllerDevice (string)</code>: the MIDI input device used for tempo control.</li>
			<li><code>sendPanMessage (boolean)</code>: set this to true to have MARGIA send MIDI signals based on a Musician's horizontal position on the screen. Default is true.</li>
			<li><code>panController (int, 0-127)</code>: the MIDI controller number of the horizontal-pan signal to be sent (if sendPanMessage = true). Default is 77.</li>
			<li><code>panWithRelativeLocations (boolean)</code>: if true, horizontal pan information of each Musician will be its position relative to all other Musicians. I.e., the left-most Musician will always have a position of 0, and the right-most Musician will always be 127. If false, position signals will be relative to the screen. I.e., an Musician on the far left side of the screen will be 0, a Musician in the center will be 64, and a Musician on the far right will be 127. Default is true.</li>
			<li><code>sendVerticalPanMessage (boolean)</code>: set this to true to have MARGIA send MIDI signals based on a Musician's vertical position on the screen. Default is true.</li>
			<li><code>verticalPanController (int, 0-127)</code>: the MIDI controller number of the vertical-pan signal to be sent (if sendVerticalPanMessage = true). Default is 78.</li>
			<li><code>verticalPanWithRelativeLocations (boolean)</code>: if true, verticalal pan information of each Musician will be its position relative to all other Musicians. I.e., the top-most Musician will always have a position of 0, and the bottom-most Musician will always be 127. If false, position signals will be relative to the screen. I.e., an Musician at the top of the screen will be 0, a Musician in the center will be 64, and a Musician on the bottom will be 127. Default is true.</li>
			<li><code>sendDepthMessage (boolean)</code>: set this to true to have MARGIA send MIDI signals based on a Musician's 3D depth position on the screen. Default is false.</li>
			<li><code>depthController (int, 0-127)</code>: the MIDI controller number of the depth signal to be sent (if sendVerticalPanMessage = true). Default is 91.</li>
			<li><code>depthWithRelativeLocations (boolean)</code>: if true, depth information of each Musician will be its position relative to all other Musicians. I.e., the rear-most Musician will always have a position of 0, and the front-most Musician will always be 127. If false, position signals will be relative to the screen. I.e., an Musician at the "back" of the screen will be 0, a Musician in the center will be 64, and a Musician in the "front" will be 127. Default is false.</li>
		</ul>
	</li>
	<li>Global UI options
		<ul>
			<li><code>showNumbers (boolean)</code>: set this to true to show labels such as Musician IDs, lock icons, and "listening" icons.</li>
			<li><code>gravity (double)</code>: The amount of gravity pulling Musicians towards the center of the screen. Use 0.0 for no gravity, positive values to pull them towards the center, and negative values to push them away from the center. Default is 5.0.</li>
			<li><code>edgeLength (int)</code>: The length, in pixels that an arrow between two Musicians should try to obtain. Note that this may be overridden by things like gravity. Default is 60.</li>
			<li><code>windSpeed (double)</code>: The speed of the "wind" that causes Musicians to rotate around the center. Positive numbers will result in clockwise rotation, while negative numbers will result in counter-clockwise rotation. However, due to how vectors are calculated, these directions will be reversed if gravity is negative. Also, wind will have no effect if gravity is 0.0. Default is 0.0.</li>
			<li><code>animateBackground (boolean)</code>: Set to true to draw ripples from each Musician. Default is false.
				<ul>
					<li><code>rippleExpansionSpeed (double)</code>: the speed at which ripples will expand. Default is 3.0</li>
					<li><code>maxActiveRipples (int)</code>: the maximum number of ripples that will be displayed globally. Default is 32.</li>
					<li>rippleScreenFraction (double)</code>: the fraction of the screen from 0.0-1.0 that ripples will expand to before dissipating. Default is 0.75</li>
				</ul>
			</li>
		</ul>
	</li>
	<li>Musician-specific UI options
		<ul>
			<li><code>locked (boolean)</code>: true means that the musician is locked in place (i.e., not affected by gravity, wind, or the push/pull of other Musicians. Default is false.</li>
			<li><code>radius (int)</code>: the size of the Musician on the screen, in pixels. Changing this also changes the "mass" of the Musician, meaning that it will have a greater tendency to pull other agents towards itself, and it will also be less affected by the pull of other agents (inverse-square law). Default is 20.</li>
			<li><code>position (x/y doubles)</code>: the position of the Musician on the screen, in pixels and fractions of pixels. Note that if a Musician's position is not locked, this will almost certainly change immediately.</li>
		</ul>
	</li>
	<li>Musician-specific Music/MIDI options
		<ul>
			<li><code>id (int)</code>: the unique ID of a Musician. This cannot be changed in the UI. If you edit a YAML file directly, ensure that all IDs are unique.</li>
			<li><code>busName (String)</code>: the name of the MIDI bus that this Musician should send over. The available options will depend on which external busses are available at runtime. The default is "All Available Busses".</li>
			<li><code>channel (int, 1-16)</code>: the MIDI channel that this Musician should send on. The default is 0. (NOTE: Java uses 0-based channels 0-15, but in the YAML file and Options window it will always be 1-based 1-16).</li>
			<li><code>instrumentProgram (int, -1 or 0-127)</code>: optional General MIDI program number to select before playing notes. The default, -1, leaves the device's current instrument unchanged. The output must support General MIDI program changes; Musicians sharing a MIDI channel also share its instrument.</li>
			<li><code>peerIds (List of Integers)</code>: a list of IDs of connected Musicians. Translates into an arrow on the screen.</li>
			<li>keyName (String)</code>: The name of the set of notes that will be available to this musician. Default is "Chromatic" meaning that all notes are available. For more information, see <a href="docs/more_about_keys.md">More about Keys</a>.</li>
			<li>range: the range of notes available to a Musician.
				<ul>
					<li><code>min (int, 0-127)</code>: the minimum MIDI note available to the Musician. Default is 48.</li>
					<li><code>max (int, 0-127)</code>: the maximum MIDI note available to the Musician. Default is 92. The max must be greater than the min. NOTE: some external instruments, such as Drum Machines, only accept notes in a small range, typically 36-47.)</li>
				</ul>
			</li>
			<li><code>muted (boolean)</code>: Set to true to "mute" a Musician. Muted musicians may still be heard by each other, but they will not actually send MIDI signals. Default is true for new Musicians.</li>
			<li><code>listening (boolean)</code>: Set to true to have a Musician listen to its connected peers, false to have it ignore them. Default is true.</li>
		</ul>
	</li>
</ul>
			
### Setup

**Update:** if you are using a more recent update of Windows 11, you can use Windows MIDI Services from Microsoft instead of loopMIDI.

>[!NOTE]
>If you already have loopMIDI and MIDI Configurator installed, uninstall them first.

1. Go to the [Windows MIDI Services](https://github.com/microsoft/MIDI/releases) page.
1. Scroll down to "Assets" and expand it.
1. Download and run the Windows.MIDI.Services.Tools installer for your computer architecture.
1. Also download and run the Windows.MIDI.Services.Transports installer for your computer architecture.
1. Click the Windows button and type "MIDI Settings" to run the MIDI settings app
1. Click "Open Configurations"
1. Click "New configuration" and add a new configuration
1. Click "Use this one" next to the new configuration
1. Click "Restart MIDI Service"
1. Close the MIDI Configurations window
1. On the MIDI Settings window, click on "Loopback Setup" at the top left
1. Click on "MIDI 1.0 Basic Loopbacks"
1. Click on "New basic loopback"
1. Type in the name "from MARGIA" and click Create
1. Click on "New basic loopback" again
1. Type in the name "to MARGIA" and click Create

>[!NOTE]
>Only continue as a fallback if the above steps didn't work for you.

These are the steps I used to test MARGIA on Windows 11. I have not tested MARGIA on any other operating system (sorry). I have tested with the Reason DAW (my DAW of choice) and Ableton, as well as VCV Rack.

1. Download and install [loopMIDI](https://www.tobias-erichsen.de/software/loopmidi.html)
1. Run loopMIDI
	<ol type="a">
	    <li>Under "New Port Name", type "loopMIDI from MARGIA"</li>
		<li>Click the + to add the new port</li>
		<li>If you plan on sending MIDI from a DAW to MARGIA, type "loopMIDI from DAW" under "New Port Name" and click the + to add the new port</li>
		<li>Close loopMIDI (if desired)</li>
	</ol>
1. Download and install [MIDIMapper Configurator](https://coolsoft.altervista.org/en/midimapper)
	<ol type="a">
		<li>Set the default port to 'loopMIDI from MARGIA'</li>
		<li>Apply and close</li>
	</ol>

If using Windows internal MIDI, stop. To use with the Reason DAW, continue:

1. In Reason:
	<ol type="a">
	<li>Open Edit -> Preferences -> Other Controls; change Bus A to "loopMIDI Port"</li>
	<li>Expand Hardware Interface</li>
	<li>Select Advanced MIDI</li>
	<li>Under "Advanced MIDI Device" for the channel that Java will be sending events to, select the instrument that events should be routed to for each MIDI channel</li>
	</ol>
	
### The GUI

- Each Musician is represented as a colored circle that starts black but glows when it is playing a note. The hue of
  the Musician is the note being played by the Musician (0-127), normalized to the range that the Musician can play. The
  saturation of the Musician's color is controlled by the velocity of the note being played (0-127). The brightness
  will start at 1.0f and decrease to 0.0f over the course of the note's duration.
- Musicians that are "muted" (i.e., they can only be heard by connected Musicians, not by us) will be semi-transparent
- Lines will glow in the color of the note emitted by the Musician.
- Each Musician will emit "ripples" when it triggers a MIDI note (if animateBackground is enabled)
- Open **Edit -> Rule Editor...** (or click **Rules...** on the toolbar) to visually design, graph, import/export, and live-reload custom YAML Musician rules.

#### Mouse controls

MARGIA uses one unified mouse interaction mode; there are no separate Add, Select, Move, or Connect mode buttons.

- **Left-click** a Musician to select it, or **Control/Command + left-click** to add or remove it from the selection.
- **Left-click empty area** to deselect all Musicians.
- **Left-drag empty area** to draw a selection box; the box replaces the existing selection.
- **Left-drag a Musician** to move it. If the Musician is not selected, dragging it replaces the selection with that Musician. A selected Musician's drag moves all selected Musicians together.
- **Shift + left-drag** from one Musician to another to toggle the directed connection between them.
- **Middle-drag** or **Control/Command + left-drag in empty area** to pan the view in 2D or 3D.
- **Right-drag** or **Alt + left-drag** to rotate the view in 3D mode. These actions have no effect in 2D mode.
- While moving in 3D, a normal drag moves Musicians left/right and up/down from the camera's perspective. **Control/Command + drag** moves them toward or away from the camera.
- Musicians lock when a move starts and remain locked after being moved. This prevents gravity, wind, and other forces from affecting them while or after the move.

#### Keyboard controls

- **Tab** selects the next musician by ID, clearing any previous selection. With no musician selected, it selects the lowest ID. After the highest ID, it wraps to the lowest unselected ID.
- **Shift+Tab** selects the previous musician by ID, clearing any previous selection. With no musician selected, it selects the highest ID. Before the lowest ID, it wraps to the highest unselected ID.
