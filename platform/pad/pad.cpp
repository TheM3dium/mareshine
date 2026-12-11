// PAD: controller 1 from the keyboard, an SDL game controller and/or a GameCube
// adapter (gc_adapter.cpp); ports 2-4 are empty. Input arrives as SDL2 events
// through the GX layer's event hook (sms_gx_set_event_callback /
// sms_gx_pump_events, weak here so the port still links and runs without
// platform/gx). Bindings load from bindings.txt
// (see README.md); SMS_BINDINGS=path overrides the location. Controller 1's
// rumble motor drives the controller in use (sms_gx_rumble).
//
// Only SDL2's stable event ABI is used (mirrored below), so this file needs no
// SDL headers or library: the 32-bit build works without i386 SDL packages.
#include "port_compat.h"
#include "port_platform.h"
#include "port_savestate.h"
#include "gc_adapter.h"
#include "touch.h"
#include <dolphin/pad.h>
#include <stdio.h>
#include <string.h>
#include <stdlib.h>
#include <strings.h>
#include <ctype.h>
#include <dlfcn.h>
#include <math.h>
#include <time.h>
#include <algorithm>
#include <unistd.h>
#include <pthread.h>
#include <atomic>
#include <string>
#include <vector>

// --- SDL2 event ABI (SDL_events.h, SDL_scancode.h, SDL_gamecontroller.h) ---
namespace sdl {
enum {
	QUIT = 0x100, WINDOWEVENT = 0x200, KEYDOWN = 0x300, KEYUP = 0x301, MOUSEMOTION = 0x400,
	JAXIS = 0x600, CAXIS = 0x650, CBUTTONDOWN = 0x651, CBUTTONUP = 0x652,
	FINGERDOWN = 0x700, FINGERUP = 0x701, FINGERMOTION = 0x702
};
enum { WINDOWEVENT_FOCUS_GAINED = 12, WINDOWEVENT_FOCUS_LOST = 13 };
struct WindowEvent {
	u32 type, timestamp, windowID;
	u8 event, p1, p2, p3;
	s32 data1, data2;
};
struct MouseMotionEvent {
	u32 type, timestamp, windowID, which, state;
	s32 x, y, xrel, yrel;
};
struct KeyboardEvent {
	u32 type, timestamp, windowID;
	u8 state, repeat, pad2, pad3;
	s32 scancode, sym;
	u16 mod;
	u32 unused;
};
struct ControllerAxisEvent {
	u32 type, timestamp;
	s32 which;
	u8 axis, p1, p2, p3;
	s16 value;
	u16 p4;
};
struct ControllerButtonEvent {
	u32 type, timestamp;
	s32 which;
	u8 button, state, p1, p2;
};
// SDL_TouchFingerEvent: x and y are fractions of the window
struct TouchFingerEvent {
	u32 type, timestamp;
	s64 touchId, fingerId;
	float x, y, dx, dy, pressure;
	u32 windowID;
};
} // namespace sdl

extern "C" {
__attribute__((weak)) void sms_gx_set_event_callback(void (*cb)(const union SDL_Event* ev));
__attribute__((weak)) void sms_gx_pump_events(void);
__attribute__((weak)) int sms_gx_rumble(unsigned short strength);
__attribute__((weak)) int GXPC_IsHeadless(void);
__attribute__((weak)) int GXPC_MouseCaptured(void);
__attribute__((weak)) int GXPC_GameInputBlocked(void);
}

// PC camera options, read by the camera code (decomp-patches/zzz-pc-camera.patch):
//   SMS_CAMERA_INVERT_X / _Y   flip the C-stick (and mouse) on that axis
//   SMS_CAMERA_SPEED=percent   scales manual camera rotation (100 = retail)
//   SMS_FREE_CAMERA=1          the camera stays where it is put (no auto swing-back)
//   SMS_MOUSE_SENSITIVITY=%    mouse look speed, when the GX layer captures the mouse
extern "C" {
int port_free_camera      = 0;
f32 port_camera_speed_x   = 1.0f;
f32 port_camera_speed_y   = 1.0f;
}

#ifdef __ANDROID__
// Mareshine's in-game menu (SunshineActivity / GameMenuActivity): Esc, the
// MENU button (Select by default) tapped twice, the controller's Home/Guide
// button or the MENU touch button ask the app to open it; the game pauses
// while it is shown.
extern "C" __attribute__((weak)) int SDL_AndroidSendMessage(uint32_t command, int param);
extern "C" __attribute__((visibility("default"))) void port_open_menu(void)
{
	static uint64_t s_last;
	timespec ts;
	clock_gettime(CLOCK_MONOTONIC, &ts);
	uint64_t now = (uint64_t)ts.tv_sec * 1000 + (uint64_t)ts.tv_nsec / 1000000;
	if (now - s_last < 800) // one press, one menu
		return;
	s_last = now;
	port_log("[pad] in-game menu requested\n");
	if (SDL_AndroidSendMessage)
		SDL_AndroidSendMessage(0x8001, 0); // SunshineActivity.COMMAND_OPEN_MENU
}
#endif

// SMS_RUMBLE_STRENGTH above 100: how much more often the game runs the motor,
// read by RumbleBase::update (decomp-patches/port-10-rumble-boost.patch).
extern "C" {
f32 port_rumble_boost = 1.0f;
}

namespace {

enum Control {
	C_A, C_B, C_X, C_Y, C_Z, C_L, C_R, C_START,
	C_DUP, C_DDOWN, C_DLEFT, C_DRIGHT,
	C_UP, C_DOWN, C_LEFT, C_RIGHT,
	C_CUP, C_CDOWN, C_CLEFT, C_CRIGHT,
	C_HALF, C_QUIT, C_LSOFT, C_RSOFT, C_SAVESTATE, C_LOADSTATE, C_COUNT
};
const char* const kControlNames[C_COUNT] = {
	"A", "B", "X", "Y", "Z", "L", "R", "START",
	"DPAD_UP", "DPAD_DOWN", "DPAD_LEFT", "DPAD_RIGHT",
	"STICK_UP", "STICK_DOWN", "STICK_LEFT", "STICK_RIGHT",
	"CSTICK_UP", "CSTICK_DOWN", "CSTICK_LEFT", "CSTICK_RIGHT",
	"HALF_TILT", "QUIT", "L_SOFT", "R_SOFT", "SAVE_STATE", "LOAD_STATE",
};
// SAVE_STATE / LOAD_STATE are the port's, not the GameCube's: a press saves a
// save state, or loads the newest (port_savestate.h). Their bindings are often
// two buttons held together (PAD_LB+PAD_RB), and holding one of the pair keeps
// the other from the game (combo_masks below).
bool is_port_action(int c) { return c == C_SAVESTATE || c == C_LOADSTATE; }
// L_SOFT / R_SOFT press L or R part of the way, analog only (no digital click):
// a light press, as on a GameCube trigger before it clicks. How far, 0..255,
// from SMS_SOFT_TRIGGER (percent, default 40). Unbound unless bindings.txt
// gives them keys or buttons.
int g_softTrigger = 102;

struct KeyName {
	const char* name;
	int code;
};
// SDL scancodes are USB HID usage IDs.
const KeyName kKeys[] = {
	{ "A", 4 }, { "B", 5 }, { "C", 6 }, { "D", 7 }, { "E", 8 }, { "F", 9 }, { "G", 10 }, { "H", 11 },
	{ "I", 12 }, { "J", 13 }, { "K", 14 }, { "L", 15 }, { "M", 16 }, { "N", 17 }, { "O", 18 }, { "P", 19 },
	{ "Q", 20 }, { "R", 21 }, { "S", 22 }, { "T", 23 }, { "U", 24 }, { "V", 25 }, { "W", 26 }, { "X", 27 },
	{ "Y", 28 }, { "Z", 29 }, { "1", 30 }, { "2", 31 }, { "3", 32 }, { "4", 33 }, { "5", 34 }, { "6", 35 },
	{ "7", 36 }, { "8", 37 }, { "9", 38 }, { "0", 39 }, { "ENTER", 40 }, { "RETURN", 40 }, { "ESCAPE", 41 },
	{ "ESC", 41 }, { "BACKSPACE", 42 }, { "TAB", 43 }, { "SPACE", 44 }, { "MINUS", 45 }, { "EQUALS", 46 },
	{ "LBRACKET", 47 }, { "RBRACKET", 48 }, { "SEMICOLON", 51 }, { "APOSTROPHE", 52 }, { "COMMA", 54 },
	{ "PERIOD", 55 }, { "SLASH", 56 }, { "F1", 58 }, { "F2", 59 }, { "F3", 60 }, { "F4", 61 },
	{ "F5", 62 }, { "F6", 63 }, { "F7", 64 }, { "F8", 65 }, { "F9", 66 }, { "F10", 67 }, { "F11", 68 },
	{ "F12", 69 },
	{ "RIGHT", 79 }, { "LEFT", 80 }, { "DOWN", 81 }, { "UP", 82 },
	{ "KP_DIVIDE", 84 }, { "KP_MULTIPLY", 85 }, { "KP_MINUS", 86 }, { "KP_PLUS", 87 }, { "KP_ENTER", 88 },
	{ "KP_1", 89 }, { "KP_2", 90 }, { "KP_3", 91 }, { "KP_4", 92 }, { "KP_5", 93 }, { "KP_6", 94 },
	{ "KP_7", 95 }, { "KP_8", 96 }, { "KP_9", 97 }, { "KP_0", 98 },
	{ "LCTRL", 224 }, { "LSHIFT", 225 }, { "LALT", 226 }, { "RCTRL", 228 }, { "RSHIFT", 229 }, { "RALT", 230 },
};

// Default bindings (documented in README.md).
const char* const kDefaultBindings =
    "A = SPACE X\n"
    "B = LSHIFT RSHIFT C\n"
    "X = V\n"
    "Y = F\n"
    "Z = Z\n"
    "L = Q\n"
    "R = E\n"
    "START = ENTER\n"
    "DPAD_UP = 1 KP_8\n"
    "DPAD_DOWN = 2 KP_2\n"
    "DPAD_LEFT = 3 KP_4\n"
    "DPAD_RIGHT = 4 KP_6\n"
    "STICK_UP = UP W\n"
    "STICK_DOWN = DOWN S\n"
    "STICK_LEFT = LEFT A\n"
    "STICK_RIGHT = RIGHT D\n"
    "CSTICK_UP = I\n"
    "CSTICK_DOWN = K\n"
    "CSTICK_LEFT = J\n"
    "CSTICK_RIGHT = L\n"
    "HALF_TILT = LCTRL\n"
    "QUIT = ESCAPE\n"
    "SAVE_STATE = F5\n"
    "LOAD_STATE = F6\n";

// A binding is one key or controller button, or two held together, written
// FIRST+SECOND (PAD_LB+PAD_RB, LCTRL+S): the second's code plus one sits above
// kComboShift.
const int kComboShift = 10;
int combo(int first, int second) { return first | (second + 1) << kComboShift; }
int combo_first(int bind) { return bind & ((1 << kComboShift) - 1); }
int combo_second(int bind) { return (bind >> kComboShift) - 1; }

const int kMaxKeys = 8;
int g_bind[C_COUNT][kMaxKeys];
int g_nbind[C_COUNT];
bool g_key[512];
// Game controller state (first controller wins).
s16 g_axis[6];
bool g_cbtn[21];

// Controller buttons a control reads, from bindings.txt names starting PAD_:
// SDL_CONTROLLER_BUTTON_* numbers, plus the two triggers (analog axes 4 and 5).
// A line lists keys, controller buttons or both; each part replaces only its
// own defaults, so a keyboard-only line keeps the controller layout.
enum { PAD_SRC_LT = 21, PAD_SRC_RT = 22, PAD_SRC_COUNT = 23 };
const KeyName kPadButtons[] = {
	{ "PAD_A", 0 }, { "PAD_B", 1 }, { "PAD_X", 2 }, { "PAD_Y", 3 }, { "PAD_BACK", 4 }, { "PAD_GUIDE", 5 },
	{ "PAD_START", 6 }, { "PAD_LSTICK", 7 }, { "PAD_RSTICK", 8 }, { "PAD_LB", 9 }, { "PAD_RB", 10 },
	{ "PAD_DPUP", 11 }, { "PAD_DPDOWN", 12 }, { "PAD_DPLEFT", 13 }, { "PAD_DPRIGHT", 14 }, { "PAD_MISC", 15 },
	{ "PAD_PADDLE1", 16 }, { "PAD_PADDLE2", 17 }, { "PAD_PADDLE3", 18 }, { "PAD_PADDLE4", 19 },
	{ "PAD_TOUCHPAD", 20 }, { "PAD_LT", PAD_SRC_LT }, { "PAD_RT", PAD_SRC_RT },
};
const int kMaxPad = 4;
int g_pbind[C_COUNT][kMaxPad];
int g_npbind[C_COUNT];
// The built-in controller layout (the one before PAD_ bindings existed).
const struct { int control, source; } kDefaultPad[] = {
	{ C_A, 0 }, { C_B, 1 }, { C_X, 2 }, { C_Y, 3 }, { C_Z, 10 }, { C_L, PAD_SRC_LT }, { C_R, PAD_SRC_RT },
	{ C_START, 6 }, { C_DUP, 11 }, { C_DDOWN, 12 }, { C_DLEFT, 13 }, { C_DRIGHT, 14 },
	{ C_SAVESTATE, combo(9, 10) }, // L1 + R1 (LB + RB)
};
bool g_inited;
// The controller's raw axes (SDL joystick axes: Android's motion ranges
// without the hat, in SDLControllerManager's order), for sticks set by hand.
const int kRawAxes = 16;
s16 g_rawAxis[kRawAxes];

// Analog sticks (Mareshine's Settings -> INPUT):
//   SMS_STICK_DEADZONE / SMS_CSTICK_DEADZONE   percent of the throw ignored around
//                                              the centre (radial; 8 by default)
//   SMS_STICK_SENSITIVITY / SMS_CSTICK_...     percent; above 100 full deflection
//                                              is reached earlier
//   SMS_CAL_LEFT / SMS_CAL_RIGHT               a physical stick's calibration from
//                                              the app: "cx,cy,minx,maxx,miny,maxy"
//                                              in raw units (-1..1)
// Deadzone and sensitivity belong to the stick's role (move / camera), the
// calibration to the physical stick (axes 0/1 left, 2/3 right).
struct StickCal {
	bool on;
	float cx, cy, minx, maxx, miny, maxy;
};
StickCal g_cal[2];
float g_dz[2]   = { 0.08f, 0.08f }; // [0] move stick, [1] camera stick
float g_sens[2] = { 1.0f, 1.0f };
// SMS_FLUDD_SENSITIVITY: percent, how far the stick has to go for FLUDD's aim
// (port_fludd_aim_axis); above 100 the game's fast turning comes earlier
float g_fludd_sens = 1.0f;
// Which controller axes each stick reads: the first of a pair (0 left, 2
// right, -1 none), or (STICK_X=jN and the like) single raw axes set by hand,
// for controllers whose sticks SDL's mapping gets wrong.
int g_stickBase[2] = { 0, 2 };
struct StickAxis {
	int idx; // -1: automatic
	int sign;
};
StickAxis g_stickAxis[2][2] = { { { -1, 1 }, { -1, 1 } }, { { -1, 1 }, { -1, 1 } } };
// SMS_FLUDD_INVERT_X / _Y: FLUDD's aim, apart from the camera (port_fludd_aim_axis)
bool g_invert_aim_x, g_invert_aim_y;

// SMS_GYRO_AIM: turning the phone aims FLUDD while R+ is held and looks around
// in the Y camera (Android, the phone's own gyroscope). SMS_GYRO_INVERT_X / _Y
// turn its axes round. SMS_GYRO_SENSITIVITY in percent: at 100 a slow turn
// aims one to one and a fast one twice as far, within the game's limits.
// SMS_GYRO_OFFSET: x,y,z in rad/s, what the phone read at rest (Calibrate gyro).
bool g_gyro_on;
float g_gyro_sens = 1.0f;
// SMS_GYRO_LOOK_SENSITIVITY: the Y camera's own, in percent. It is set lower than
// FLUDD's because the game limits that one's speed (TMario::squating) and not this.
float g_gyro_look_sens = 1.0f;
bool g_gyro_held;             // this frame: R+ down
bool g_gyro_invert_x, g_gyro_invert_y;
unsigned g_gyro_frame, g_gyro_looked; // pad reads; the last one with the Y camera's look
float g_gyro_aim[2];          // this frame: the turn in rad/s, in the aim's directions
float g_gyro_offset[3];
bool env_on(const char* name);
void gyro_read_settings()
{
	g_gyro_on       = env_on("SMS_GYRO_AIM");
	g_gyro_invert_x = env_on("SMS_GYRO_INVERT_X");
	g_gyro_invert_y = env_on("SMS_GYRO_INVERT_Y");
	const char* e   = getenv("SMS_GYRO_SENSITIVITY");
	const float pct = e && atof(e) > 0 ? (float)atof(e) : 100.0f;
	g_gyro_sens     = pct / 100.0f;
	const char* look = getenv("SMS_GYRO_LOOK_SENSITIVITY");
	g_gyro_look_sens = (look && atof(look) > 0 ? (float)atof(look) : 50.0f) / 100.0f;
	const char* off = getenv("SMS_GYRO_OFFSET");
	if (!off || sscanf(off, "%f,%f,%f", &g_gyro_offset[0], &g_gyro_offset[1], &g_gyro_offset[2]) != 3)
		g_gyro_offset[0] = g_gyro_offset[1] = g_gyro_offset[2] = 0;
}

// The MENU button's controller buttons (SMS_PAD_MAP MENU, Select by default):
// tapped twice, they open the in-game menu.
int g_menuButtons[4], g_nMenuButtons;
// SMS_SWEEP's presses this frame (port_sweep_input, port_sweep_cstick)
u16 g_sweepButtons;
u8 g_sweepTriggerL;
s8 g_sweepCx;
// SMS_CAMERA_INVERT_X / SMS_CAMERA_INVERT_Y=1 flip the C-stick, which only
// turns the camera.
bool g_invert_cx, g_invert_cy;
// mouse look (see above): its speed, and the motion not yet given to the camera
float g_mouseSens = 1.0f;
int g_mouseDX, g_mouseDY;
// Input is ignored while another window has focus: SDL still reports
// controllers then (SDL_JOYSTICK_ALLOW_BACKGROUND_EVENTS), so a controller used
// in another app would also play the game. Losing focus releases everything
// held; a button still down when focus returns counts once pressed again.
// SMS_BACKGROUND_INPUT=1 keeps input live without focus (scripted presses too).
// Starts focused, so a window system that never reports focus changes nothing.
bool g_focused = true, g_backgroundInput;

// Rumble. The GameCube's motor is only on or off: the game rumbles weakly by
// running it on some frames only (RumbleMgr), and the controller plays it the
// same way. SMS_RUMBLE=0 turns it off; SMS_RUMBLE_STRENGTH=percent scales it
// (SDL controllers only: the GameCube adapter's motors are on or off too).
// Above 100 the motor is at full strength and the game runs it on more frames
// (port_rumble_boost, decomp-patches/port-10), on every controller.
u16 g_rumbleStrength = 0xFFFF;
bool g_motor; // controller 1's motor, as the game last set it

// Sends the motor's state, off while another window has focus.
void update_rumble()
{
	const bool on = g_motor && g_focused && g_rumbleStrength;
	if (sms_gx_rumble)
		sms_gx_rumble(on ? g_rumbleStrength : 0);
	gc_adapter_rumble(on);
}

void stop_rumble_at_exit()
{
	if (!g_motor)
		return;
	g_motor = false;
	update_rumble();
	gc_adapter_flush_rumble();
}

void release_app_triggers();
void release_all()
{
	release_app_triggers();
	memset(g_key, 0, sizeof g_key);
	memset(g_axis, 0, sizeof g_axis);
	memset(g_cbtn, 0, sizeof g_cbtn);
	g_mouseDX = g_mouseDY = 0;
}

bool env_on(const char* name)
{
	const char* e = getenv(name);
	return e && *e && strcmp(e, "0") != 0;
}
float env_percent(const char* name, float lo, float hi)
{
	const char* v = getenv(name);
	if (!v || !*v)
		return 1.0f;
	float f = (float)atof(v) / 100.0f;
	return f < lo ? lo : f > hi ? hi : f;
}

int pad_code(const char* name)
{
	for (size_t i = 0; i < sizeof kPadButtons / sizeof kPadButtons[0]; i++)
		if (strcasecmp(kPadButtons[i].name, name) == 0)
			return kPadButtons[i].code;
	return -1;
}

int key_code(const char* name)
{
	for (size_t i = 0; i < sizeof kKeys / sizeof kKeys[0]; i++)
		if (strcasecmp(kKeys[i].name, name) == 0)
			return kKeys[i].code;
	if (name[0] == '#')
		return atoi(name + 1); // raw scancode
	return -1;
}

void parse_bindings(const char* text, const char* source)
{
	const char* p = text;
	int line      = 0;
	while (*p) {
		line++;
		char buf[256];
		size_t n = strcspn(p, "\n");
		if (n >= sizeof buf)
			n = sizeof buf - 1;
		memcpy(buf, p, n);
		buf[n] = 0;
		p += n + (p[n] == '\n');
		char* hash = strchr(buf, '#');
		if (hash && (hash == buf || hash[-1] == ' ' || hash[-1] == '\t'))
			*hash = 0;
		char* eq = strchr(buf, '=');
		if (!eq)
			continue;
		*eq        = 0;
		char* name = strtok(buf, " \t");
		if (!name)
			continue;
		int c = -1;
		for (int i = 0; i < C_COUNT; i++)
			if (strcasecmp(kControlNames[i], name) == 0)
				c = i;
		if (c < 0) {
			port_log("[pad] %s:%d: unknown control '%s'\n", source, line, name);
			continue;
		}
		int keys[kMaxKeys], nkeys = 0, pads[kMaxPad], npads = 0;
		bool anyKey = false, anyPad = false;
		for (char* k = strtok(eq + 1, " \t,"); k; k = strtok(NULL, " \t,")) {
			// FIRST+SECOND: two keys or two controller buttons held together
			char* second = strchr(k, '+');
			if (second)
				*second++ = 0;
			const bool pad = strncasecmp(k, "PAD_", 4) == 0;
			if (second && (strncasecmp(second, "PAD_", 4) == 0) != pad) {
				port_log("[pad] %s:%d: '%s+%s' mixes a key and a controller button\n", source, line, k, second);
				continue;
			}
			if (pad) {
				anyPad   = true;
				int code = pad_code(k), code2 = second ? pad_code(second) : -1;
				if (code < 0 || (second && code2 < 0))
					port_log("[pad] %s:%d: unknown controller button '%s'\n", source, line, code < 0 ? k : second);
				else if (npads < kMaxPad)
					pads[npads++] = second ? combo(code, code2) : code;
				continue;
			}
			anyKey   = true;
			int code = key_code(k), code2 = second ? key_code(second) : -1;
			if (code < 0 || code >= 512 || (second && (code2 < 0 || code2 >= 512)))
				port_log("[pad] %s:%d: unknown key '%s'\n", source, line, code < 0 || code >= 512 ? k : second);
			else if (nkeys < kMaxKeys)
				keys[nkeys++] = second ? combo(code, code2) : code;
		}
		// each part replaces only its own defaults; an empty line clears the keys
		if (anyKey || !anyPad) {
			memcpy(g_bind[c], keys, sizeof keys[0] * nkeys);
			g_nbind[c] = nkeys;
		}
		if (anyPad) {
			memcpy(g_pbind[c], pads, sizeof pads[0] * npads);
			g_npbind[c] = npads;
			char list[96] = "";
			for (int i = 0; i < npads; i++)
				for (int part = 0; part < 2; part++)
					for (size_t j = 0; j < sizeof kPadButtons / sizeof kPadButtons[0]; j++)
						if (kPadButtons[j].code == (part ? combo_second(pads[i]) : combo_first(pads[i])))
							snprintf(list + strlen(list), sizeof list - strlen(list), "%s%s",
							         part ? "+" : " ", kPadButtons[j].name);
			port_log("[pad] %s: controller %s =%s\n", source, kControlNames[c], npads ? list : " (none)");
		}
	}
}

void on_event(const union SDL_Event* ev)
{
	u32 type = *(const u32*)ev;
	if (type == sdl::WINDOWEVENT) {
		const sdl::WindowEvent* w = (const sdl::WindowEvent*)ev;
		if (w->event == sdl::WINDOWEVENT_FOCUS_LOST && g_focused && !g_backgroundInput) {
			g_focused = false;
			release_all();
			update_rumble();
			port_log("[pad] window lost focus: ignoring input\n");
		} else if (w->event == sdl::WINDOWEVENT_FOCUS_GAINED && !g_focused) {
			g_focused = true;
			update_rumble();
			port_log("[pad] window has focus: input back on\n");
		}
		return;
	}
	if (!g_focused)
		return;
	// the screen's fingers go to the touch controls (touch.cpp); a controller
	// used hides them while SMS_TOUCH_CONTROLS is auto
	if (type == sdl::FINGERDOWN || type == sdl::FINGERMOTION || type == sdl::FINGERUP) {
		const sdl::TouchFingerEvent* f = (const sdl::TouchFingerEvent*)ev;
		touch_controls_finger(f->fingerId, type == sdl::FINGERDOWN ? 0 : type == sdl::FINGERMOTION ? 1 : 2, f->x, f->y);
		return;
	}
	if (type == sdl::CBUTTONDOWN
	    || (type == sdl::CAXIS && abs(((const sdl::ControllerAxisEvent*)ev)->value) > 16000))
		touch_controls_controller_used();
	switch (type) {
	case sdl::KEYDOWN:
	case sdl::KEYUP: {
		const sdl::KeyboardEvent* k = (const sdl::KeyboardEvent*)ev;
		if (k->scancode >= 0 && k->scancode < 512)
			g_key[k->scancode] = type == sdl::KEYDOWN;
		if (type == sdl::KEYDOWN)
			for (int i = 0; i < g_nbind[C_QUIT]; i++)
				if (g_bind[C_QUIT][i] == k->scancode) {
#ifdef __ANDROID__
					if (!k->repeat)
						port_open_menu(); // Esc opens the in-game menu; quitting is there
#else
					port_log("[pad] quit key pressed\n");
					exit(0);
#endif
				}
		break;
	}
	case sdl::MOUSEMOTION: {
		const sdl::MouseMotionEvent* m = (const sdl::MouseMotionEvent*)ev;
		if (GXPC_MouseCaptured && GXPC_MouseCaptured()) {
			g_mouseDX += m->xrel;
			g_mouseDY += m->yrel;
		}
		break;
	}
	case sdl::JAXIS: {
		const sdl::ControllerAxisEvent* a = (const sdl::ControllerAxisEvent*)ev; // same layout
		if (a->axis < kRawAxes)
			g_rawAxis[a->axis] = a->value;
		break;
	}
	case sdl::CAXIS: {
		const sdl::ControllerAxisEvent* a = (const sdl::ControllerAxisEvent*)ev;
		if (a->axis < 6)
			g_axis[a->axis] = a->value;
		break;
	}
	case sdl::CBUTTONDOWN:
	case sdl::CBUTTONUP: {
		const sdl::ControllerButtonEvent* b = (const sdl::ControllerButtonEvent*)ev;
		if (b->button < 21)
			g_cbtn[b->button] = type == sdl::CBUTTONDOWN;
		break;
	}
	}
}

// Android: the triggers as the app reads them from the controller's own events
// (SunshineActivity), beside SDL's two controller axes. SDL's mapping for an
// Android controller knows a trigger only as its fifth or sixth axis: L2/R2
// sent as keys (a handheld's triggers set to digital, rear buttons assigned to
// L2/R2) never reach it, and an axis in another place does not either, while
// the app's assignment screen takes both.
std::atomic<int> g_appTrigger[2];        // 0..255 from LTRIGGER/BRAKE, RTRIGGER/GAS
std::atomic<int64_t> g_appTriggerKey[2]; // when the L2/R2 key went down (ms), 0 = up

int64_t trigger_ms()
{
	timespec ts;
	clock_gettime(CLOCK_MONOTONIC, &ts);
	return (int64_t)ts.tv_sec * 1000 + ts.tv_nsec / 1000000;
}

// Once per trigger and source, so a report shows what the controller sends.
void trigger_seen(int side, int source)
{
	static std::atomic<bool> s_seen[2][3];
	static const char* const kSource[3] = { "SDL's controller axis", "the controller's own axis", "the L2/R2 key" };
	if (!s_seen[side][source].exchange(true))
		port_log("[pad] trigger %c: %s\n", side ? 'R' : 'L', kSource[source]);
}

// A trigger's travel that counts as all the way, of 255: some triggers stop a
// little short of their range, and the click needs the end of it. The click
// (250 after scaling) comes at about 90% of the travel; SMS_TRIGGER_CLICK
// moves it (stick_init), for short-throw triggers that reach 90% too easily.
int g_triggerFull = 235;

// How far a trigger is pressed, 0..255.
int trigger(int source)
{
	const int side = source == PAD_SRC_LT ? 0 : 1;
	const int sdl = g_axis[4 + side] > 0 ? g_axis[4 + side] * 255 / 32767 : 0;
	const int app = g_focused ? g_appTrigger[side].load() : 0;
	if (sdl >= 26)
		trigger_seen(side, 0);
	if (app >= 26)
		trigger_seen(side, 1);
	const int analog = std::max(sdl, app);
	if (analog > 0)
		return std::min(255, analog * 255 / g_triggerFull);
	// The key with no travel beside it is a digital trigger: a full press. An
	// analog trigger's key comes with its axis, which may arrive a moment later.
	const int64_t key = g_focused ? g_appTriggerKey[side].load() : 0;
	if (key != 0 && trigger_ms() - key >= 40) {
		trigger_seen(side, 2);
		return 255;
	}
	return 0;
}

void release_app_triggers()
{
	for (int i = 0; i < 2; i++) {
		g_appTrigger[i] = 0;
		g_appTriggerKey[i] = 0;
	}
}

// Keys and controller buttons the game does not see, because the other half
// of a port action's two-button binding is held (combo_masks).
bool g_keyMasked[512], g_padMasked[PAD_SRC_COUNT];

bool pad_down(int s) { return s == PAD_SRC_LT || s == PAD_SRC_RT ? trigger(s) >= 250 : g_cbtn[s]; }
// Pressed at all: a trigger part of the way counts.
bool pad_touched(int s) { return s == PAD_SRC_LT || s == PAD_SRC_RT ? trigger(s) >= 26 : g_cbtn[s]; }

// Holding one half of a port action's two-button binding (LB of LB+RB) hides
// the other half from the game until that is let go, so saving a state with
// L1 + R1 (LB + RB) does not also press Z.
void combo_masks()
{
	bool key[512] = {}, pad[PAD_SRC_COUNT] = {};
	for (int c = 0; c < C_COUNT; c++) {
		if (!is_port_action(c))
			continue;
		for (int i = 0; i < g_nbind[c]; i++) {
			const int a = combo_first(g_bind[c][i]), b = combo_second(g_bind[c][i]);
			if (b >= 0) {
				key[a] = key[a] || g_key[b];
				key[b] = key[b] || g_key[a];
			}
		}
		for (int i = 0; i < g_npbind[c]; i++) {
			const int a = combo_first(g_pbind[c][i]), b = combo_second(g_pbind[c][i]);
			if (b >= 0) {
				pad[a] = pad[a] || pad_touched(b);
				pad[b] = pad[b] || pad_touched(a);
			}
		}
	}
	for (int k = 0; k < 512; k++)
		g_keyMasked[k] = key[k] || (g_keyMasked[k] && g_key[k]);
	for (int s = 0; s < PAD_SRC_COUNT; s++)
		g_padMasked[s] = pad[s] || (g_padMasked[s] && pad_touched(s));
}

// A control's bound keys or controller buttons (a trigger counts once it
// clicks); a two-button binding needs both. The game's controls skip what
// combo_masks hides.
bool held(int c)
{
	const bool game = !is_port_action(c);
	for (int i = 0; i < g_nbind[c]; i++) {
		const int a = combo_first(g_bind[c][i]), b = combo_second(g_bind[c][i]);
		if (g_key[a] && !(game && g_keyMasked[a]) && (b < 0 || (g_key[b] && !(game && g_keyMasked[b]))))
			return true;
	}
	for (int i = 0; i < g_npbind[c]; i++) {
		const int a = combo_first(g_pbind[c][i]), b = combo_second(g_pbind[c][i]);
		if (pad_down(a) && !(game && g_padMasked[a]) && (b < 0 || (pad_down(b) && !(game && g_padMasked[b]))))
			return true;
	}
	return false;
}

// L or R's analog pressure: its triggers' own travel, full for a key or button.
int analog_trigger(int c)
{
	int v = 0;
	for (int i = 0; i < g_npbind[c]; i++) {
		const int s = g_pbind[c][i];
		if ((s == PAD_SRC_LT || s == PAD_SRC_RT) && !g_padMasked[s])
			v = std::max(v, trigger(s));
	}
	return held(c) ? 255 : v;
}

void stick_init()
{
	const char* dz[2] = { "SMS_STICK_DEADZONE", "SMS_CSTICK_DEADZONE" };
	const char* se[2] = { "SMS_STICK_SENSITIVITY", "SMS_CSTICK_SENSITIVITY" };
	for (int i = 0; i < 2; i++) {
		if (const char* e = getenv(dz[i]); e && *e) {
			float v = (float)atof(e) / 100.0f;
			g_dz[i] = v < 0 ? 0 : v > 0.6f ? 0.6f : v;
		}
		if (const char* e = getenv(se[i]); e && *e) {
			float v = (float)atof(e) / 100.0f;
			g_sens[i] = v < 0.25f ? 0.25f : v > 3.0f ? 3.0f : v;
		}
	}
	// L/R's click at this percent of the travel: the scaled travel reaches
	// the click (250) there
	g_triggerFull = 235;
	if (const char* e = getenv("SMS_TRIGGER_CLICK"); e && *e) {
		const int pct = atoi(e) < 50 ? 50 : atoi(e) > 100 ? 100 : atoi(e);
		g_triggerFull = pct * 255 * 255 / (100 * 250);
		static int s_logged = -1;
		if (s_logged != pct) {
			s_logged = pct;
			port_log("[pad] L/R pressed all the way at %d%% of the travel\n", pct);
		}
	}
	g_fludd_sens = 1.0f;
	if (const char* e = getenv("SMS_FLUDD_SENSITIVITY"); e && *e) {
		float v = (float)atof(e) / 100.0f;
		g_fludd_sens = v < 0.25f ? 0.25f : v > 3.0f ? 3.0f : v;
	}
	const char* cal[2] = { "SMS_CAL_LEFT", "SMS_CAL_RIGHT" };
	for (int i = 0; i < 2; i++) {
		StickCal& c = g_cal[i];
		const char* e = getenv(cal[i]);
		c.on = e && sscanf(e, "%f,%f,%f,%f,%f,%f", &c.cx, &c.cy, &c.minx, &c.maxx, &c.miny, &c.maxy) == 6
		       && c.maxx > c.cx && c.minx < c.cx && c.maxy > c.cy && c.miny < c.cy;
		if (c.on)
			port_log("[pad] %s stick calibrated: centre %.3f,%.3f x %.2f..%.2f y %.2f..%.2f\n", i ? "right" : "left",
			         c.cx, c.cy, c.minx, c.maxx, c.miny, c.maxy);
	}
	if (g_dz[0] != 0.08f || g_dz[1] != 0.08f || g_sens[0] != 1.0f || g_sens[1] != 1.0f)
		port_log("[pad] sticks: dead zone %d%%/%d%%, sensitivity %d%%/%d%%\n", (int)(g_dz[0] * 100 + 0.5f),
		         (int)(g_dz[1] * 100 + 0.5f), (int)(g_sens[0] * 100 + 0.5f), (int)(g_sens[1] * 100 + 0.5f));
}

float cal_axis(float v, float c, float mn, float mx)
{
	float r = v >= c ? (v - c) / (mx - c > 0.05f ? mx - c : 0.05f) : (v - c) / (c - mn > 0.05f ? c - mn : 0.05f);
	return r > 1 ? 1 : r < -1 ? -1 : r;
}

// A controller stick (role 0 move, 1 camera) as GameCube stick units (about
// +-100 at the rim, y up), with its dead zone, sensitivity and calibration.
void read_stick(int role, int* ox, int* oy)
{
	const int base = g_stickBase[role];
	if (base < 0) {
		*ox = *oy = 0;
		return;
	}
	float fx = g_axis[base] / 32767.0f, fy = g_axis[base + 1] / 32767.0f;
	const StickAxis* hand = g_stickAxis[role];
	if (hand[0].idx >= 0)
		fx = hand[0].sign * (g_rawAxis[hand[0].idx] / 32767.0f);
	if (hand[1].idx >= 0)
		fy = hand[1].sign * (g_rawAxis[hand[1].idx] / 32767.0f);
	const StickCal& c = g_cal[base >= 2 ? 1 : 0];
	if (c.on) {
		fx = cal_axis(fx, c.cx, c.minx, c.maxx);
		fy = cal_axis(fy, c.cy, c.miny, c.maxy);
	}
	float r = sqrtf(fx * fx + fy * fy);
	float dz = g_dz[role];
	if (r <= dz || r < 1e-4f) {
		*ox = *oy = 0;
		return;
	}
	float nr = (r - dz) / (1.0f - dz) * g_sens[role];
	if (nr > 1.0f)
		nr = 1.0f;
	fx *= nr / r;
	fy *= nr / r;
	*ox = (int)lrintf(fx * 100.0f);
	*oy = (int)lrintf(-fy * 100.0f);
}

#ifdef __ANDROID__
// Mareshine's controller mapping (Settings -> Controller, SMS_PAD_MAP): which
// SDL controller button (bN) or trigger axis (a4, a5) drives each control, e.g.
//   A=b0 B=b1 Z=b9,b4 L=a4 R=a5 R_SOFT=b10 STICK=a0 CSTICK=a2 STICK_X=-j3
// "none" unbinds one. STICK and CSTICK name the first axis of a stick (a0
// left, a2 right); STICK_X/_Y and CSTICK_X/_Y=[-]jN a single raw axis by hand.
// HOTKEY held with SAVE_STATE or LOAD_STATE saves or loads (two-button
// bindings here, with their masking); MENU tapped twice opens the menu.
// It becomes the PAD_ bindings above, in place of their defaults.
const char* const kMareshinePadMap =
    "A=b0 B=b1 X=b2 Y=b3 Z=b9 L=a4 R=a5 R_SOFT=b10 START=b6 "
    "DPAD_UP=b11 DPAD_DOWN=b12 DPAD_LEFT=b13 DPAD_RIGHT=b14 STICK=a0 CSTICK=a2 "
    "HOTKEY=b4 SAVE_STATE=b10 LOAD_STATE=b9 MENU=b4"; // Select held: + R1 quick save, + L1 quick load;
                                                      // Select tapped twice: the quick menu

void parse_pad_map(const char* text, int hotkey[4], int& nHotkey, int save[4], int& nSave, int load[4], int& nLoad)
{
	static const struct {
		const char* name;
		int control; // -1 one of the special ones below
	} kNames[] = {
		{ "A", C_A }, { "B", C_B }, { "X", C_X }, { "Y", C_Y }, { "Z", C_Z }, { "L", C_L }, { "R", C_R },
		{ "R_SOFT", C_RSOFT }, { "L_SOFT", C_LSOFT }, { "START", C_START }, { "DPAD_UP", C_DUP },
		{ "DPAD_DOWN", C_DDOWN }, { "DPAD_LEFT", C_DLEFT }, { "DPAD_RIGHT", C_DRIGHT }, { "STICK", -1 },
		{ "CSTICK", -1 }, { "HOTKEY", -1 }, { "SAVE_STATE", -1 }, { "LOAD_STATE", -1 }, { "MENU", -1 },
	};
	char buf[1024];
	snprintf(buf, sizeof buf, "%s", text);
	char* save_ = NULL;
	for (char* tok = strtok_r(buf, " \t;\n", &save_); tok; tok = strtok_r(NULL, " \t;\n", &save_)) {
		char* eq = strchr(tok, '=');
		if (!eq)
			continue;
		*eq = 0;
		const char* v = eq + 1;
		static const char* const kAxes[4] = { "STICK_X", "STICK_Y", "CSTICK_X", "CSTICK_Y" };
		bool axis = false;
		for (int i = 0; i < 4 && !axis; i++)
			if (!strcasecmp(kAxes[i], tok)) {
				axis = true;
				StickAxis& a = g_stickAxis[i / 2][i % 2];
				a = { -1, 1 };
				const int sign = *v == '-' ? -1 : 1;
				const char* j = v + (*v == '-');
				if (j[0] == 'j' && isdigit((unsigned char)j[1]) && atoi(j + 1) < kRawAxes)
					a = { atoi(j + 1), sign };
			}
		if (axis)
			continue;
		int which = -1;
		for (size_t i = 0; i < sizeof kNames / sizeof kNames[0]; i++)
			if (!strcasecmp(kNames[i].name, tok))
				which = (int)i;
		if (which < 0) {
			port_log("[pad] SMS_PAD_MAP: unknown control '%s'\n", tok);
			continue;
		}
		const char* name = kNames[which].name;
		// the sources: SDL buttons, the trigger axes; a stick's first axis
		int src[4], n = 0, stick = -1;
		char list[64];
		snprintf(list, sizeof list, "%s", v);
		char* save2 = NULL;
		for (char* part = strtok_r(list, ",", &save2); part && n < 4; part = strtok_r(NULL, ",", &save2)) {
			const int idx = isdigit((unsigned char)part[1]) ? atoi(part + 1) : -1;
			if (part[0] == 'b' && idx >= 0 && idx < 21)
				src[n++] = idx;
			else if (part[0] == 'a' && (idx == 4 || idx == 5))
				src[n++] = idx == 4 ? PAD_SRC_LT : PAD_SRC_RT;
			else if (part[0] == 'a' && (idx == 0 || idx == 2))
				stick = idx;
		}
		if (!strcmp(name, "STICK") || !strcmp(name, "CSTICK")) {
			g_stickBase[name[0] == 'C'] = stick;
		} else if (!strcmp(name, "HOTKEY") || !strcmp(name, "SAVE_STATE") || !strcmp(name, "LOAD_STATE")) {
			int* out = name[0] == 'H' ? hotkey : name[0] == 'S' ? save : load;
			int& count = name[0] == 'H' ? nHotkey : name[0] == 'S' ? nSave : nLoad;
			memcpy(out, src, sizeof src[0] * n);
			count = n;
		} else if (!strcmp(name, "MENU")) {
			memcpy(g_menuButtons, src, sizeof src[0] * n);
			g_nMenuButtons = n;
		} else {
			const int c = kNames[which].control;
			memcpy(g_pbind[c], src, sizeof src[0] * n);
			g_npbind[c] = n;
		}
	}
}

// The app's mapping in place of the built-in controller layout.
void apply_pad_map()
{
	int hotkey[4], save[4], load[4], nHotkey = 0, nSave = 0, nLoad = 0;
	parse_pad_map(kMareshinePadMap, hotkey, nHotkey, save, nSave, load, nLoad);
	if (const char* r = getenv("SMS_R1_SOFT_SPRAY"))
		if (!strcmp(r, "0"))
			parse_pad_map("Z=b9,b4,b10 R_SOFT=none", hotkey, nHotkey, save, nSave, load, nLoad);
	if (const char* m = getenv("SMS_PAD_MAP")) {
		parse_pad_map(m, hotkey, nHotkey, save, nSave, load, nLoad);
		port_log("[pad] controller mapping: %s\n", m);
	}
	// HOTKEY + SAVE_STATE / LOAD_STATE: every pair of their buttons
	g_npbind[C_SAVESTATE] = g_npbind[C_LOADSTATE] = 0;
	for (int h = 0; h < nHotkey; h++) {
		for (int i = 0; i < nSave && g_npbind[C_SAVESTATE] < kMaxPad; i++)
			g_pbind[C_SAVESTATE][g_npbind[C_SAVESTATE]++] = combo(hotkey[h], save[i]);
		for (int i = 0; i < nLoad && g_npbind[C_LOADSTATE] < kMaxPad; i++)
			g_pbind[C_LOADSTATE][g_npbind[C_LOADSTATE]++] = combo(hotkey[h], load[i]);
	}
}
#endif

double pad_seconds()
{
	timespec ts;
	clock_gettime(CLOCK_MONOTONIC, &ts);
	return ts.tv_sec + ts.tv_nsec * 1e-9;
}

void autopress_init();

void init()
{
	if (g_inited)
		return;
	g_inited = true;
	port_free_camera    = env_on("SMS_FREE_CAMERA");
	port_camera_speed_x = port_camera_speed_y = env_percent("SMS_CAMERA_SPEED", 0.1f, 4.0f);
	g_mouseSens         = env_percent("SMS_MOUSE_SENSITIVITY", 0.05f, 10.0f);
	g_backgroundInput   = env_on("SMS_BACKGROUND_INPUT") || env_on("SMS_AUTOPRESS");
	if (g_backgroundInput)
		port_log("[pad] input stays on while the window is in the background\n");
	if (const char* e = getenv("SMS_SOFT_TRIGGER"))
		if (*e) {
			// stays below the click (250), or it would no longer be a soft press
			const int pct = atoi(e) < 5 ? 5 : atoi(e) > 95 ? 95 : atoi(e);
			g_softTrigger = pct * 255 / 100;
			port_log("[pad] soft L/R press: %d%%\n", pct);
		}
	if (const char* e = getenv("SMS_RUMBLE"))
		if (*e && !env_on("SMS_RUMBLE")) {
			g_rumbleStrength = 0;
			port_log("[pad] rumble off\n");
		}
	if (const char* e = getenv("SMS_RUMBLE_STRENGTH"))
		if (*e && g_rumbleStrength) {
			const int pct    = atoi(e) < 0 ? 0 : atoi(e) > 200 ? 200 : atoi(e);
			g_rumbleStrength = (u16)((pct < 100 ? pct : 100) * 0xFFFF / 100);
			port_rumble_boost = pct > 100 ? pct / 100.0f : 1.0f;
			port_log("[pad] rumble strength: %d%%\n", pct);
		}
	atexit(stop_rumble_at_exit);
	if (port_free_camera || port_camera_speed_x != 1.0f)
		port_log("[pad] camera: free camera %s, speed %d%%\n", port_free_camera ? "on" : "off",
		         (int)(port_camera_speed_x * 100.0f + 0.5f));
	for (size_t i = 0; i < sizeof kDefaultPad / sizeof kDefaultPad[0]; i++)
		g_pbind[kDefaultPad[i].control][g_npbind[kDefaultPad[i].control]++] = kDefaultPad[i].source;
	parse_bindings(kDefaultBindings, "defaults");
#ifdef __ANDROID__
	apply_pad_map();
	if (!getenv("SMS_SOFT_TRIGGER"))
		g_softTrigger = 180; // Mareshine's soft R: spraying while running
#endif
	stick_init();
	g_invert_cx = env_on("SMS_CAMERA_INVERT_X");
	g_invert_cy = env_on("SMS_CAMERA_INVERT_Y");
	g_invert_aim_x = env_on("SMS_FLUDD_INVERT_X");
	g_invert_aim_y = env_on("SMS_FLUDD_INVERT_Y");
	gyro_read_settings();
	if (g_invert_cx || g_invert_cy)
		port_log("[pad] camera inverted:%s%s\n", g_invert_cx ? " X" : "", g_invert_cy ? " Y" : "");
	const char* path = getenv("SMS_BINDINGS");
	if (!path)
		path = "bindings.txt";
	FILE* f = fopen(path, "r");
	if (!f && !getenv("SMS_BINDINGS")) {
		path = "../../bindings.txt"; // running from build/<os>-<arch>/
		f    = fopen(path, "r");
	}
	if (f) {
		static char text[16384];
		size_t n = fread(text, 1, sizeof text - 1, f);
		text[n]  = 0;
		fclose(f);
		parse_bindings(text, path);
		port_log("[pad] loaded key bindings from %s\n", path);
	}
	gc_adapter_start();
	if (sms_gx_set_event_callback)
		sms_gx_set_event_callback(on_event);
	else
		port_log("[pad] no GX/SDL event source linked: controller 1 stays idle\n");
}

#ifdef __ANDROID__
// The app changed the controller settings while the game ran (its quick
// menu, SMS_PAD_REV): the controller's bindings, sticks and inversions are
// read again, from the built-in layout up.
void reload_pad_settings()
{
	memset(g_npbind, 0, sizeof g_npbind);
	for (size_t i = 0; i < sizeof kDefaultPad / sizeof kDefaultPad[0]; i++)
		g_pbind[kDefaultPad[i].control][g_npbind[kDefaultPad[i].control]++] = kDefaultPad[i].source;
	g_stickBase[0] = 0;
	g_stickBase[1] = 2;
	for (auto& role : g_stickAxis)
		for (auto& a : role)
			a = { -1, 1 };
	g_dz[0] = g_dz[1] = 0.08f;
	g_sens[0] = g_sens[1] = 1.0f;
	apply_pad_map();
	stick_init();
	g_invert_cx    = env_on("SMS_CAMERA_INVERT_X");
	g_invert_cy    = env_on("SMS_CAMERA_INVERT_Y");
	g_invert_aim_x = env_on("SMS_FLUDD_INVERT_X");
	g_invert_aim_y = env_on("SMS_FLUDD_INVERT_Y");
	gyro_read_settings();
	port_log("[pad] controller settings changed in the app: applied\n");
}

void check_pad_settings()
{
	static int s_poll;
	static std::string s_rev;
	if (++s_poll < 30)
		return;
	s_poll = 0;
	const char* rev = getenv("SMS_PAD_REV");
	if (!rev || s_rev == rev)
		return;
	s_rev = rev;
	reload_pad_settings();
}
#endif

// --- Test input: SMS_AUTOPRESS=control@field[+hold],... ------------------------
// e.g. SMS_AUTOPRESS=start@600,a@900+20 presses Start at retrace 600 and A at
// 900 (held for 20 retraces; default 8). With the GX layer's SDL window the
// press goes through the real keyboard path: an SDL key event carrying the
// control's first bound key is pushed with SDL_PushEvent. Without SDL the key
// state is set directly.
struct AutoPress {
	int control;
	u32 at, until;
	bool down, done;
};
std::vector<AutoPress> g_auto;
typedef int (*PushEventFn)(void* ev);
PushEventFn g_push;

void autopress_init()
{
	const char* e = getenv("SMS_AUTOPRESS");
	if (!e || !*e)
		return;
	char buf[1024];
	strncpy(buf, e, sizeof buf - 1);
	buf[sizeof buf - 1] = 0;
	for (char* tok = strtok(buf, ","); tok; tok = strtok(NULL, ",")) {
		char* at = strchr(tok, '@');
		if (!at)
			continue;
		*at        = 0;
		u32 hold   = 8;
		char* plus = strchr(at + 1, '+');
		if (plus)
			hold = (u32)atoi(plus + 1);
		int c = -1;
		for (int i = 0; i < C_COUNT; i++)
			if (strcasecmp(kControlNames[i], tok) == 0)
				c = i;
		if (c < 0 || g_nbind[c] == 0) {
			port_log("[pad] SMS_AUTOPRESS: unknown or unbound control '%s'\n", tok);
			continue;
		}
		AutoPress a = { c, (u32)atoi(at + 1), 0, false, false };
		a.until     = a.at + hold;
		g_auto.push_back(a);
	}
	// Headless runs have no SDL event loop: set the key state directly.
	if (!(GXPC_IsHeadless && GXPC_IsHeadless()))
		g_push = (PushEventFn)dlsym(RTLD_DEFAULT, "SDL_PushEvent");
	port_log("[pad] SMS_AUTOPRESS: %u scripted presses via %s\n", (unsigned)g_auto.size(),
	         g_push ? "SDL_PushEvent (keyboard path)" : "direct key state");
}

void send_key(int scancode, bool down)
{
	if (g_push) {
		union {
			sdl::KeyboardEvent k;
			u8 raw[56];
		} ev;
		memset(&ev, 0, sizeof ev);
		ev.k.type     = down ? sdl::KEYDOWN : sdl::KEYUP;
		ev.k.state    = down ? 1 : 0;
		ev.k.scancode = scancode;
		if (g_push(&ev) >= 0)
			return;
	}
	g_key[scancode] = down;
}

// Both keys of a two-key binding, the first pressed first.
void send_binding(int bind, bool down)
{
	send_key(combo_first(bind), down);
	if (combo_second(bind) >= 0)
		send_key(combo_second(bind), down);
}

} // namespace

#ifdef __ANDROID__
#include <jni.h>
// SunshineActivity hands on the triggers it reads (registered in
// platform/android/mareshine_jni.cpp).
extern "C" JNIEXPORT void JNICALL Java_io_github_them3dium_mareshine_SunshineActivity_nativeTriggers(JNIEnv*, jclass, jint left, jint right)
{
	g_appTrigger[0] = std::min(255, std::max(0, (int)left));
	g_appTrigger[1] = std::min(255, std::max(0, (int)right));
}
extern "C" JNIEXPORT void JNICALL Java_io_github_them3dium_mareshine_SunshineActivity_nativeTriggerKey(JNIEnv*, jclass, jint side, jboolean down)
{
	if (side == 0 || side == 1)
		g_appTriggerKey[side] = down ? trigger_ms() : 0;
}
#endif

extern "C" void port_pad_autopress_field(u32 field)
{
	for (size_t i = 0; i < g_auto.size(); i++) {
		AutoPress& a = g_auto[i];
		if (a.done)
			continue;
		if (!a.down && field >= a.at) {
			a.down = true;
			port_log("[pad] autopress %s down at field %u\n", kControlNames[a.control], field);
			send_binding(g_bind[a.control][0], true);
		} else if (a.down && field >= a.until) {
			a.done = true;
			send_binding(g_bind[a.control][0], false);
		}
	}
}

// SAVE_STATE's first binding as the pause menu's hint names it
// (port_savestate.h): the keyboard's key names, or a controller's buttons as
// that kind of controller labels them, indexed by SDL button (kPadButtons).
extern "C" int port_pad_savestate_labels(int style, char labels[2][16])
{
	static const char* const kXbox[PAD_SRC_COUNT] = {
		"A", "B", "X", "Y", "View", "Xbox", "Menu", "LS", "RS", "LB", "RB", "Up", "Down", "Left", "Right",
		"Share", "P1", "P2", "P3", "P4", "Touchpad", "LT", "RT",
	};
	static const char* const kPlayStation[PAD_SRC_COUNT] = {
		"Cross", "Circle", "Square", "Triangle", "Create", "PS", "Options", "L3", "R3", "L1", "R1", "Up", "Down",
		"Left", "Right", "Mic", "P1", "P2", "P3", "P4", "Touchpad", "L2", "R2",
	};
	static const char* const kSteamDeck[PAD_SRC_COUNT] = {
		"A", "B", "X", "Y", "View", "Steam", "Menu", "L3", "R3", "L1", "R1", "Up", "Down", "Left", "Right",
		"...", "L4", "R4", "L5", "R5", "Touchpad", "L2", "R2",
	};
	init();
	labels[0][0] = labels[1][0] = 0;
	const bool keyboard = style == 0;
	if (keyboard ? !g_nbind[C_SAVESTATE] : !g_npbind[C_SAVESTATE])
		return 0;
	const int bind = keyboard ? g_bind[C_SAVESTATE][0] : g_pbind[C_SAVESTATE][0];
	const int parts[2] = { combo_first(bind), combo_second(bind) };
	int n = 0;
	for (int i = 0; i < 2 && parts[i] >= 0; i++, n++) {
		const char* name = nullptr;
		if (keyboard) {
			for (size_t k = 0; k < sizeof kKeys / sizeof kKeys[0] && !name; k++)
				if (kKeys[k].code == parts[i])
					name = kKeys[k].name;
		} else if (parts[i] < PAD_SRC_COUNT) {
			name = (style == 2 ? kPlayStation : style == 3 ? kSteamDeck : kXbox)[parts[i]];
		}
		if (name)
			snprintf(labels[i], 16, "%s", name);
		else
			snprintf(labels[i], 16, "#%d", parts[i]);
	}
	return n;
}

extern "C" BOOL PADInit()
{
	init();
	return TRUE;
}
extern "C" int PADReset(unsigned long) { return TRUE; }
extern "C" BOOL PADRecalibrate(u32) { return TRUE; }
extern "C" BOOL PADSync(void) { return TRUE; }
extern "C" void PADSetSpec(u32) {}
extern "C" void PADSetAnalogMode(u32) {}
extern "C" void PADSetSamplingRate(unsigned long) {}
#ifdef __ANDROID__
// Mareshine's vibration: on the controllers in use (SMS_VIBRATION_CONTROLLER)
// and on the phone itself (SMS_VIBRATION_PHONE), each in percent of full
// strength (80 by default, 0 off); the in-game menu and the game's own Rumble
// option (rumble_game.cpp) can change both while the game runs. The game
// rumbles weakly by switching the motor on in only some frames (RumbleMgr);
// here that becomes one steady rumble, as strong as the share of frames it is
// on, until it stays off a few frames.
extern "C" int port_vibration_percent(const char* name)
{
	const char* e = getenv(name);
	int p         = e && *e ? atoi(e) : 80;
	return p < 0 ? 0 : p > 100 ? 100 : p;
}

extern "C" void PADControlMotor(s32 chan, u32 command)
{
	if (chan != 0)
		return;
	init();
	static float s_duty;
	static int s_offFrames = 99, s_level, s_refresh;
	static bool s_pads, s_phone; // where it rumbles now
	if (!g_focused)
		command = PAD_MOTOR_STOP;
	s_duty      = s_duty * 0.85f + (command == PAD_MOTOR_RUMBLE ? 0.15f : 0.0f);
	s_offFrames = command == PAD_MOTOR_RUMBLE ? 0 : s_offFrames + 1;
	// strength in quarters (0 = off), at least a quarter while it rumbles
	int level = s_offFrames > 4 ? 0 : 1 + (int)(s_duty * 3.0f + 0.5f);
	if (level > 4)
		level = 4;
	g_motor = level > 0;
	if (level == s_level && (level == 0 || ++s_refresh < 30)) // renewed about once a second
		return;
	s_refresh = 0;
	s_level   = level;
	const int padPct   = level ? port_vibration_percent("SMS_VIBRATION_CONTROLLER") : 0;
	const int phonePct = level ? port_vibration_percent("SMS_VIBRATION_PHONE") : 0;
	// the game's strength times the setting; a weak rumble stays one that is felt
	auto strength = [level](int pct) {
		float f = level / 4.0f * pct / 100.0f;
		return f < 0.12f ? 0.12f : f;
	};
	if ((padPct || s_pads) && sms_gx_rumble)
		sms_gx_rumble(padPct ? (unsigned short)(strength(padPct) * 65535.0f) : 0);
	// SDL drives only controllers its HIDAPI drivers run: the app the others
	// (SunshineActivity.COMMAND_PAD_RUMBLE)
	if ((padPct || s_pads) && SDL_AndroidSendMessage)
		SDL_AndroidSendMessage(0x800A, padPct ? (int)(strength(padPct) * 255.0f) : 0);
	gc_adapter_rumble(padPct > 0);
	if ((phonePct || s_phone) && SDL_AndroidSendMessage) // SunshineActivity.COMMAND_RUMBLE
		SDL_AndroidSendMessage(0x8005, phonePct ? (int)(strength(phonePct) * 255.0f) : 0);
	s_pads  = padPct > 0;
	s_phone = phonePct > 0;
}
#else
extern "C" void PADControlMotor(s32 chan, u32 command)
{
	if (chan != 0)
		return;
	init();
	g_motor = command == PAD_MOTOR_RUMBLE;
	update_rumble();
}
#endif
extern "C" void PADControlAllMotors(const u32* commands) { PADControlMotor(0, commands[0]); }

extern "C" __attribute__((weak)) int port_trace_pad_read(struct PADStatus* status);

#ifdef __ANDROID__
// SDL's sensor API, found at run time as the rest of this file finds SDL.
namespace {
struct GyroApi {
	int (*wasInit)(uint32_t);
	int (*initSub)(uint32_t);
	int (*num)(void);
	int (*type)(int);
	void* (*open)(int);
	void (*close)(void*);
	void (*update)(void);
	int (*data)(void*, float*, int);
	int (*orientation)(int);
};

// Device axes (x right, y up, as in portrait) to the screen's: the turn about
// its up axis aims sideways, about its right axis up and down. A positive turn
// about up takes the phone's back to the left; about right, upward.
void gyro_screen_axes(int orientation, const float* v, float* aboutUp, float* aboutRight)
{
	const bool flipped = orientation == 2; // SDL_ORIENTATION_LANDSCAPE_FLIPPED
	*aboutUp           = flipped ? -v[0] : v[0];
	*aboutRight        = flipped ? v[1] : -v[1];
}

// A steady aim with no dead point, after Jibb Smart's GyroWiki ("Good gyro
// controls", "Soft tiered smoothing"): slow turns (hand shake) are averaged and
// fade towards nothing at a standstill, while fast turns pass as they are. Slow,
// meant turns still count, which a hard cut-off would swallow.
const float kGyroSmoothTo = 0.14f; // rad/s (8 degrees a second): from here on, not averaged
const float kGyroSoft     = 0.087f; // rad/s (5 degrees a second): from here on, not faded
const float kGyroFast     = 1.31f;  // rad/s (75 degrees a second): from here on, twice as far
enum { kGyroSmoothFrames = 6 };
float g_gyroSmooth[kGyroSmoothFrames][2];
int g_gyroSmoothAt;

void gyro_steady(float* aim)
{
	const float mag    = sqrtf(aim[0] * aim[0] + aim[1] * aim[1]);
	const float direct = std::max(0.0f, std::min(1.0f, (mag - kGyroSmoothTo / 2) / (kGyroSmoothTo / 2)));
	float avg[2]       = { 0, 0 };
	for (int a = 0; a < 2; a++)
		g_gyroSmooth[g_gyroSmoothAt][a] = aim[a] * (1 - direct);
	g_gyroSmoothAt = (g_gyroSmoothAt + 1) % kGyroSmoothFrames;
	for (const auto& past : g_gyroSmooth) {
		avg[0] += past[0] / kGyroSmoothFrames;
		avg[1] += past[1] / kGyroSmoothFrames;
	}
	aim[0] = aim[0] * direct + avg[0];
	aim[1] = aim[1] * direct + avg[1];
	const float out = sqrtf(aim[0] * aim[0] + aim[1] * aim[1]);
	if (out < kGyroSoft) {
		aim[0] *= out / kGyroSoft;
		aim[1] *= out / kGyroSoft;
	}
	// finer when slow, further when fast
	const float gain = 1.0f + std::min(out / kGyroFast, 1.0f);
	aim[0] *= gain;
	aim[1] *= gain;
}

void gyro_update()
{
	static GyroApi api;
	static void* sensor;
	static bool looked, failed;
	g_gyro_aim[0] = g_gyro_aim[1] = 0;
	if (!g_gyro_on || failed) {
		if (!g_gyro_on && sensor) {
			api.close(sensor);
			sensor = nullptr;
		}
		return;
	}
	if (!looked) {
		looked = true;
		*(void**)&api.wasInit     = dlsym(RTLD_DEFAULT, "SDL_WasInit");
		*(void**)&api.initSub     = dlsym(RTLD_DEFAULT, "SDL_InitSubSystem");
		*(void**)&api.num         = dlsym(RTLD_DEFAULT, "SDL_NumSensors");
		*(void**)&api.type        = dlsym(RTLD_DEFAULT, "SDL_SensorGetDeviceType");
		*(void**)&api.open        = dlsym(RTLD_DEFAULT, "SDL_SensorOpen");
		*(void**)&api.close       = dlsym(RTLD_DEFAULT, "SDL_SensorClose");
		*(void**)&api.update      = dlsym(RTLD_DEFAULT, "SDL_SensorUpdate");
		*(void**)&api.data        = dlsym(RTLD_DEFAULT, "SDL_SensorGetData");
		*(void**)&api.orientation = dlsym(RTLD_DEFAULT, "SDL_GetDisplayOrientation");
		if (!api.wasInit || !api.initSub || !api.num || !api.type || !api.open || !api.close || !api.update
		    || !api.data || !api.orientation) {
			port_log("[pad] gyro aiming: SDL's sensor functions are missing\n");
			failed = true;
			return;
		}
	}
	if (!sensor) {
		if (!api.wasInit(0x20u /* SDL_INIT_VIDEO */))
			return; // the window comes first
		if (api.initSub(0x8000u /* SDL_INIT_SENSOR */) != 0) {
			port_log("[pad] gyro aiming: no sensors here\n");
			failed = true;
			return;
		}
		for (int i = 0, n = api.num(); i < n && !sensor; i++)
			if (api.type(i) == 2 /* SDL_SENSOR_GYRO */)
				sensor = api.open(i);
		port_log("[pad] gyro aiming: %s\n", sensor ? "on" : "this device has no gyroscope");
		if (!sensor) {
			failed = true;
			return;
		}
	}
	api.update();
	float v[3];
	if (api.data(sensor, v, 3) != 0)
		return;
	for (int i = 0; i < 3; i++)
		v[i] -= g_gyro_offset[i];
	float aboutUp, aboutRight;
	gyro_screen_axes(api.orientation(0), v, &aboutUp, &aboutRight);
	float aim[2] = { -aboutUp, -aboutRight }; // tipping the top away aims down, as players expect
	gyro_steady(aim);
	g_gyro_aim[0] = g_gyro_invert_x ? -aim[0] : aim[0];
	g_gyro_aim[1] = g_gyro_invert_y ? -aim[1] : aim[1];
}
} // namespace
#else
namespace {
void gyro_update() {}
} // namespace
#endif

extern "C" u32 PADRead(PADStatus* status)
{
	// A .dtm movie (platform/trace, SMS_MOVIE) replaces live input.
	if (port_trace_pad_read && port_trace_pad_read(status))
		return PAD_CHAN0_BIT;
	init();
	static bool autoInited;
	if (!autoInited) {
		autoInited = true;
		autopress_init();
	}
	if (sms_gx_pump_events)
		sms_gx_pump_events();
	for (int i = 0; i < 4; i++) {
		memset(&status[i], 0, sizeof status[i]);
		status[i].err = i == 0 ? PAD_ERR_NONE : PAD_ERR_NO_CONTROLLER;
	}
#ifdef __ANDROID__
	check_pad_settings();
	// The in-game menu: MENU (Select by default) tapped twice, or the
	// Home/Guide button, which then does not reach the game. One tap alone
	// asks the app to say so ("Press SELECT twice"); a tap is a press let go
	// within a third of a second that saved or loaded nothing meanwhile.
	{
		static bool s_guideWas;
		const bool guide = g_cbtn[5];
		if (guide && !s_guideWas)
			port_open_menu();
		s_guideWas = guide;
		g_cbtn[5]  = false;
		static bool s_menuWas, s_menuUsed;
		static double s_menuDown, s_lastTap = -10;
		bool menu = false;
		for (int i = 0; i < g_nMenuButtons; i++)
			menu = menu || pad_down(g_menuButtons[i]);
		const double now = pad_seconds();
		if (menu) {
			if (!s_menuWas) {
				s_menuUsed = false;
				s_menuDown = now;
			}
			if (held(C_SAVESTATE) || held(C_LOADSTATE))
				s_menuUsed = true;
		} else if (s_menuWas && !s_menuUsed && now - s_menuDown < 0.35) {
			if (now - s_lastTap < 0.6) {
				s_lastTap = -10;
				port_open_menu();
			} else {
				s_lastTap = now;
				if (SDL_AndroidSendMessage)
					SDL_AndroidSendMessage(0x8008, 1); // SunshineActivity.COMMAND_HINT: "Press SELECT twice"
			}
		}
		s_menuWas = menu;
	}
#endif
	combo_masks();
	const bool blocked = GXPC_GameInputBlocked && GXPC_GameInputBlocked();
	// Port actions on their press, not while a menu has the input.
	static bool wasSave, wasLoad;
	const bool save = held(C_SAVESTATE), load = held(C_LOADSTATE);
	if (save && !wasSave && !blocked)
		port_savestate_hotkey(PORT_SAVESTATE_HOTKEY_SAVE);
	if (load && !wasLoad && !blocked)
		port_savestate_hotkey(PORT_SAVESTATE_HOTKEY_LOAD_NEWEST);
	wasSave = save;
	wasLoad = load;
	if (blocked) {
		g_gyro_held   = false;
		g_gyro_aim[0] = g_gyro_aim[1] = 0;
		return PAD_CHAN0_BIT;
	}
	PADStatus& s = status[0];
	u16 b        = 0;
	static const struct {
		int control;
		u16 bit;
	} map[] = {
		{ C_A, PAD_BUTTON_A },          { C_B, PAD_BUTTON_B },          { C_X, PAD_BUTTON_X },
		{ C_Y, PAD_BUTTON_Y },          { C_Z, PAD_TRIGGER_Z },         { C_START, PAD_BUTTON_START },
		{ C_DUP, PAD_BUTTON_UP },       { C_DDOWN, PAD_BUTTON_DOWN },   { C_DLEFT, PAD_BUTTON_LEFT },
		{ C_DRIGHT, PAD_BUTTON_RIGHT },
	};
	for (size_t i = 0; i < sizeof map / sizeof map[0]; i++)
		if (held(map[i].control))
			b |= map[i].bit;
	// Triggers: analog from the bound triggers; a key or button is a full press
	// (analog 255 plus the digital click).
	int tl = analog_trigger(C_L);
	int tr = analog_trigger(C_R);
	if (held(C_LSOFT))
		tl = std::max(tl, g_softTrigger);
	if (held(C_RSOFT))
		tr = std::max(tr, g_softTrigger);
	if (tl >= 250)
		b |= PAD_TRIGGER_L;
	if (tr >= 250)
		b |= PAD_TRIGGER_R;
	// once each, for a report: a trigger that never gets here cannot click
	static bool s_clicked[2];
	for (int i = 0; i < 2; i++)
		if ((i ? tr : tl) >= 250 && !s_clicked[i]) {
			s_clicked[i] = true;
			port_log("[pad] %c pressed all the way for the first time\n", i ? 'R' : 'L');
		}
	// GameCube adapter (gc_adapter.cpp): buttons, sticks, triggers.
	GcAdapterInput gc;
	const bool haveGc = g_focused && gc_adapter_read(&gc);
	if (haveGc) {
		if (gc.b1 & 0x01) b |= PAD_BUTTON_A;
		if (gc.b1 & 0x02) b |= PAD_BUTTON_B;
		if (gc.b1 & 0x04) b |= PAD_BUTTON_X;
		if (gc.b1 & 0x08) b |= PAD_BUTTON_Y;
		if (gc.b1 & 0x10) b |= PAD_BUTTON_LEFT;
		if (gc.b1 & 0x20) b |= PAD_BUTTON_RIGHT;
		if (gc.b1 & 0x40) b |= PAD_BUTTON_DOWN;
		if (gc.b1 & 0x80) b |= PAD_BUTTON_UP;
		if (gc.b2 & 0x01) b |= PAD_BUTTON_START;
		if (gc.b2 & 0x02) b |= PAD_TRIGGER_Z;
		if (gc.b2 & 0x04) b |= PAD_TRIGGER_R;
		if (gc.b2 & 0x08) b |= PAD_TRIGGER_L;
		int al = gc.lt, ar = gc.rt; // less a fixed rest margin
		al = al > 30 ? (al - 30) * 255 / 225 : 0;
		ar = ar > 30 ? (ar - 30) * 255 / 225 : 0;
		if (al > tl) tl = al;
		if (ar > tr) tr = ar;
		if (gc.b2 & 0x08) tl = 255;
		if (gc.b2 & 0x04) tr = 255;
	}
	s.triggerLeft  = (u8)tl;
	s.triggerRight = (u8)tr;
	s.analogA      = (b & PAD_BUTTON_A) ? 255 : 0;
	s.analogB      = (b & PAD_BUTTON_B) ? 255 : 0;
	s.button       = b;
	// Sticks are reported raw (a real stick reads about +-100 at the rim);
	// the decomp's PADClamp (libs/dolphin/src/pad/Padclamp.c) then applies the dead
	// zone and the octagon exactly as on hardware. Keys give full deflection
	// (half with HALF_TILT).
	int full = held(C_HALF) ? 50 : 100;
	int x = held(C_RIGHT) * full - held(C_LEFT) * full;
	int y = held(C_UP) * full - held(C_DOWN) * full;
	if (x && y) {
		x = x * 7 / 10;
		y = y * 7 / 10;
	}
	int sx, sy, pcx, pcy;
	read_stick(0, &sx, &sy);
	read_stick(1, &pcx, &pcy);
	int cx = held(C_CRIGHT) * 100 - held(C_CLEFT) * 100;
	int cy = held(C_CUP) * 100 - held(C_CDOWN) * 100;
	if (haveGc && (gc.lx || gc.ly)) { sx = gc.lx; sy = gc.ly; }
	if (haveGc && (gc.cx || gc.cy)) { pcx = gc.cx; pcy = gc.cy; }
	s.stickX    = (s8)(x ? x : sx);
	s.stickY    = (s8)(y ? y : sy);
	cx          = cx ? cx : pcx;
	cy          = cy ? cy : pcy;
	s.substickX = (s8)(g_invert_cx ? -cx : cx);
	s.substickY = (s8)(g_invert_cy ? -cy : cy);
	touch_controls_pad(&s);
	g_gyro_held = (s.button & PAD_TRIGGER_R) != 0;
	g_gyro_frame++;
	gyro_update();
	// SMS_SWEEP's presses (System/Application.cpp, port_sweep_input)
	if (g_sweepButtons) {
		s.button |= g_sweepButtons;
		if (g_sweepTriggerL)
			s.triggerLeft = (u8)g_sweepTriggerL;
	}
	if (g_sweepCx)
		s.substickX = g_sweepCx;
	return PAD_CHAN0_BIT;
}

// Mouse look: the motion since the last call, in C-stick units (1.0 is full
// deflection for one frame), with the camera's inversion applied. Returns 0
// when the mouse has not moved.
extern "C" int port_camera_take_mouse(f32* dx, f32* dy)
{
	*dx = *dy = 0.0f;
	// a camera swipe on the touchscreen turns the normal camera the same way
	float sx, sy;
	const int swiped = touch_controls_take_swipe(&sx, &sy);
	if (!g_mouseDX && !g_mouseDY) {
		*dx = sx;
		*dy = sy;
		return swiped;
	}
	const float k = 0.02f * g_mouseSens;
	// moving the mouse right turns the view right, as the C-stick pushed left does
	*dx = -(float)g_mouseDX * k;
	*dy = -(float)g_mouseDY * k;
	if (g_invert_cx)
		*dx = -*dx;
	if (g_invert_cy)
		*dy = -*dy;
	*dx += sx;
	*dy += sy;
	g_mouseDX = g_mouseDY = 0;
	return 1;
}

// SMS_SWEEP (decomp patch zzzzzz-sweep-01): the buttons it holds this frame,
// the clock it times frames with, and a watchdog: a game thread that stops
// calling port_sweep_heartbeat for SMS_SWEEP_HANG seconds (60) is a hang,
// which aborts the process, so the run can be started again after it.
extern "C" void port_sweep_input(u16 buttons, s8 triggerL)
{
	g_sweepButtons  = buttons;
	g_sweepTriggerL = (u8)triggerL;
	g_sweepCx       = 0;
}

// The C-stick held sideways (the camera turning), until the next port_sweep_input
extern "C" void port_sweep_cstick(s8 x) { g_sweepCx = x; }

extern "C" double port_sweep_seconds(void)
{
	struct timespec t;
	clock_gettime(CLOCK_MONOTONIC, &t);
	return t.tv_sec + t.tv_nsec * 1e-9;
}

// CPU time of the calling thread (the game's work, without its waits)
extern "C" double port_sweep_thread_seconds(void)
{
	struct timespec t;
	clock_gettime(CLOCK_THREAD_CPUTIME_ID, &t);
	return t.tv_sec + t.tv_nsec * 1e-9;
}

namespace {
std::atomic<double> g_sweepBeat{0};
void* sweep_watchdog(void*)
{
	const char* e    = getenv("SMS_SWEEP_HANG");
	const double max = e && atof(e) > 0 ? atof(e) : 60.0;
	for (;;) {
		sleep(2);
		const double beat = g_sweepBeat.load();
		if (beat > 0 && port_sweep_seconds() - beat > max) {
			port_log("[sweep] no frame for %.0f s: hang, aborting\n", max);
			abort();
		}
	}
	return nullptr;
}
} // namespace

extern "C" void port_sweep_heartbeat(void)
{
	static bool started;
	if (!started) {
		started = true;
		pthread_t t;
		if (pthread_create(&t, nullptr, sweep_watchdog, nullptr) == 0)
			pthread_detach(t);
	}
	g_sweepBeat.store(port_sweep_seconds());
}

// FLUDD's aim is turned where the game reads it (decomp-patches/port-05),
// never in PADRead: the same left stick walks, strafes and works the menus.
namespace {
float fludd_axis(float value, int axis);
}

extern "C" float port_fludd_aim_axis(float value, int axis)
{
	// the stick's sensitivity for aiming; the Y camera's look keeps the stick as it is
	if (axis == 0 || axis == 1)
		value = std::max(-1.0f, std::min(1.0f, value * g_fludd_sens));
	return fludd_axis(value, axis);
}

namespace {
float fludd_axis(float value, int axis)
{
	init();
	const bool flip = axis == 0 ? g_invert_aim_x : axis == 1 && g_invert_aim_y;
	value           = flip ? -value : value;
	// the Y camera has its own reads (port_fludd_look_axis), and the stick moves it alone there
	if (!g_gyro_held || (axis != 0 && axis != 1) || g_gyro_aim[axis] == 0.0f || g_gyro_frame - g_gyro_looked <= 1)
		return value;
	// rad/s to the aim's value, for the game's 30 steps a second (1 rad/s is
	// 347.7 of its angle units a step). The stick and the phone add up, up to
	// a stick's full deflection.
	const float step = g_gyro_aim[axis] * g_gyro_sens * 347.7f;
	float out;
	if (axis == 0) {
		// sideways: TMario::squating turns 0x100 a step at full, and undoes here
		// its slow first part (mSquatRotMid*: 0.05 of that speed at 0.7 of the stick)
		const float mid = 0.7f, midVal = 0.05f;
		const float rot = std::min(fabsf(step) / 256.0f, 1.0f);
		out             = rot < midVal ? mid * rot / midVal : mid + (1.0f - mid) * (rot - midVal) / (1.0f - midVal);
		if (step < 0.0f)
			out = -out;
	} else {
		// up and down: calcGunAngle moves a tenth of value * mRButtonMult (10000) a step
		out = step / 1000.0f;
	}
	return std::max(-1.0f, std::min(1.0f, value + out));
}
} // namespace

extern "C" float port_fludd_look_axis(float value, int axis, float speed)
{
	value         = fludd_axis(value, axis);
	g_gyro_looked = g_gyro_frame;
	if ((axis != 0 && axis != 1) || g_gyro_aim[axis] == 0.0f || speed <= 0.0f)
		return value;
	// a stick to the right or up reads negative here (ctrlLButtonCamera_). Sideways
	// the speed is in angle units a step; up and down the camera's whole range is
	// 0 to 1, taken as about 90 degrees: 0.0212 of it a step for 1 rad/s.
	const float step = (axis == 0 ? g_gyro_aim[0] * 347.7f : g_gyro_aim[1] * 0.0212f) * g_gyro_look_sens;
	return value - step / speed;
}

// PADClamp comes from the decomp (libs/dolphin/src/pad/Padclamp.c, see CMakeLists.txt).
