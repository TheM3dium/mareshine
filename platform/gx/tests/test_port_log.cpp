// The port's log (platform/port_runtime.cpp) for the test programs, which are
// built without the runtime: to stderr.
#include <cstdarg>
#include <cstdio>

extern "C" void port_log(const char* fmt, ...)
{
	va_list ap;
	va_start(ap, fmt);
	vfprintf(stderr, fmt, ap);
	va_end(ap);
}
