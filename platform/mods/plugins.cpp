// Mareshine's plugins: native code a mod brings along (src/port_include/
// mareshine_plugin.h). SMS_PLUGIN lists their files (';' between them); the
// launcher sets it for the mod that is played, from its folder (on Android
// after copying the file into the app's own storage: shared storage is
// mounted without execute rights). The plugins' module on BetterSunshineEngine
// (platform/mods/plugins/src/plugin_bridge.cpp) starts them when the code mods
// load, and fills in what the engine provides.

#include "../../src/port_include/mareshine_plugin.h"

#include <cstdarg>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

#if defined(_WIN32)
#include <windows.h>
#else
#include <dlfcn.h>
#endif
#if defined(__ANDROID__)
#include <android/dlext.h>
#endif

#ifndef MARESHINE_PLUGIN_GAME
#define MARESHINE_PLUGIN_GAME "unknown"
#endif

extern "C" int sms_mod_register(int kind, uint32_t addr, uintptr_t value, int enabled, const char* file,
                                int line);
extern "C" void sms_mod_code_write(uint32_t addr, uint32_t value, int size);

// The game build plugins are made for (cmake/plugins.cmake), for the tools
// that build them.
extern "C" const char mareshine_game_build[] = MARESHINE_PLUGIN_GAME;

namespace {

std::vector<std::string> plugin_files()
{
	std::vector<std::string> files;
	const char* e = getenv("SMS_PLUGIN");
	if (!e)
		return files;
	std::string all = e;
	size_t start = 0;
	while (start <= all.size()) {
		size_t end = all.find(';', start);
		if (end == std::string::npos)
			end = all.size();
		if (end > start)
			files.push_back(all.substr(start, end - start));
		start = end + 1;
	}
	return files;
}

void host_log(const char* fmt, ...)
{
	char line[1024];
	va_list ap;
	va_start(ap, fmt);
	vsnprintf(line, sizeof line, fmt, ap);
	va_end(ap);
	size_t n = strlen(line);
	fprintf(stderr, "[plugin] %s%s", line, n && line[n - 1] == '\n' ? "" : "\n");
}

int host_patch(int kind, uint32_t addr, uintptr_t value)
{
	return sms_mod_register(kind, addr, value, 1, "plugin", 0);
}

// Where the plugins are loaded, folded into one number (sms_plugin_anchor).
uint64_t g_anchor = 0;

#if defined(__ANDROID__)
// Android: the bootstrap reserves a stretch right after the game for plugins
// (SMS_PLUGIN_REGION, "address,size" in hex), a 16 MiB slot for each, so a
// plugin is at the same address whenever the game is. Null when there is no
// such stretch, the slot is taken or the library does not fit it: the caller
// then loads it wherever the system puts it.
void* open_in_slot(const char* path, int index)
{
	const char* e = getenv("SMS_PLUGIN_REGION");
	unsigned long long at = 0, size = 0;
	const unsigned long long slot = 16ull << 20;
	if (!e || sscanf(e, "%llx,%llx", &at, &size) != 2 || (unsigned long long)(index + 1) * slot > size)
		return nullptr;
	android_dlextinfo info{};
	info.flags         = ANDROID_DLEXT_RESERVED_ADDRESS;
	info.reserved_addr = (void*)(uintptr_t)(at + (unsigned long long)index * slot);
	info.reserved_size = (size_t)slot;
	return android_dlopen_ext(path, RTLD_NOW | RTLD_LOCAL, &info);
}
#endif

void* open_library(const char* path, int index, std::string* error)
{
#if defined(_WIN32)
	(void)index;
	HMODULE h = LoadLibraryA(path);
	if (!h) {
		char buf[64];
		snprintf(buf, sizeof buf, "error %lu", (unsigned long)GetLastError());
		*error = buf;
	}
	return (void*)h;
#else
	void* h = nullptr;
#if defined(__ANDROID__)
	h = open_in_slot(path, index);
	if (!h)
		fprintf(stderr, "[plugin] %s: not in its reserved slot (%s); loading it elsewhere\n", path,
		        getenv("SMS_PLUGIN_REGION") ? dlerror() : "none reserved");
#else
	(void)index;
#endif
	if (!h)
		h = dlopen(path, RTLD_NOW | RTLD_LOCAL);
	if (!h)
		*error = dlerror();
	return h;
#endif
}

void* find_symbol(void* lib, const char* name)
{
#if defined(_WIN32)
	return (void*)GetProcAddress((HMODULE)lib, name);
#else
	return dlsym(lib, name);
#endif
}

} // namespace

extern "C" int sms_plugin_count(void) { return (int)plugin_files().size(); }

// A number that is the same only while the same plugins are started at the
// same addresses; 0 with none (platform/savestate: part of what a state must
// match to be loaded exactly).
extern "C" uint64_t sms_plugin_anchor(void) { return g_anchor; }

// Loads plugin `index` of SMS_PLUGIN and starts it with `host` (the engine's
// part filled in by the caller): 0 when it started.
extern "C" int sms_plugin_start(int index, MareshineHost* host)
{
	std::vector<std::string> files = plugin_files();
	if (index < 0 || index >= (int)files.size() || !host)
		return -1;
	const char* path = files[index].c_str();
	std::string error;
	void* lib = open_library(path, index, &error);
	if (!lib) {
		fprintf(stderr, "[plugin] %s does not load: %s\n", path, error.c_str());
		return -1;
	}
	const char* built = (const char*)find_symbol(lib, "mareshine_plugin_game");
	if (!built || strcmp(built, MARESHINE_PLUGIN_GAME) != 0) {
		fprintf(stderr, "[plugin] %s is made for game build %s, this is %s: not started\n", path,
		        built ? built : "(none)", MARESHINE_PLUGIN_GAME);
		return -1;
	}
	mareshine_plugin_start_t start = (mareshine_plugin_start_t)find_symbol(lib, "mareshine_plugin_start");
	if (!start) {
		fprintf(stderr, "[plugin] %s has no mareshine_plugin_start\n", path);
		return -1;
	}
	static std::string version, dir;
	const char* v = getenv("SMS_APP_VERSION");
	const char* d = getenv("SMS_GAME_MOD");
	version = v ? v : "";
	dir     = d ? d : "";
	host->abi         = MARESHINE_PLUGIN_ABI;
	host->size        = sizeof(MareshineHost);
	host->app_version = version.c_str();
	host->mod_dir     = dir.c_str();
	host->log         = host_log;
	host->patch       = host_patch;
	host->code_write  = sms_mod_code_write;
	// Where it is, for save states: the game's memory holds pointers into a
	// started plugin (what it registered), which are good only while the
	// plugin is at the same address.
	uintptr_t base = (uintptr_t)lib;
#if !defined(_WIN32)
	Dl_info dl;
	if (dladdr((const void*)start, &dl) && dl.dli_fbase)
		base = (uintptr_t)dl.dli_fbase;
#endif
	g_anchor = (g_anchor ^ ((uint64_t)base + (uint64_t)index + 1)) * 1099511628211ull;
	int rc = start(host);
	fprintf(stderr, "[plugin] %s started (%d) at %p\n", path, rc, (void*)base);
	return rc;
}
