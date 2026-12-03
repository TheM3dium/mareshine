/* printf formatting that treats the format string as plain bytes.
 *
 * The game's object names are Shift-JIS, and it builds some of them with
 * snprintf ("バナナツリー（スケール） %d"). Android 8.0 and 8.1 decode the format
 * string as UTF-8 while looking for '%' and give up with -1 on the first
 * Shift-JIS byte, so the name comes out empty, the object is not found and
 * the game crashes on the null result (Bianco Hills episode 1, when the
 * hillside rises). Android 9 and later, glibc and the GameCube's MSL all
 * copy such bytes through.
 *
 * On Android the linker routes every snprintf, sprintf, vsnprintf and
 * vsprintf in the game library through the wrappers at the end of this file
 * (-Wl,--wrap, CMakeLists.txt). A format of plain ASCII goes straight to the
 * C library as before; only one with other bytes takes the path below, which
 * copies the text itself and hands the C library one conversion at a time. */
#include <limits.h>
#include <stdarg.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <wchar.h>

static void put_literal(char* dst, size_t size, size_t* pos, char c)
{
	if (*pos + 1 < size)
		dst[*pos] = c;
	++*pos;
}

/* Adds what one conversion printed: snprintf's count, or stops on its error. */
#define PUT_CONV(...)                                                         \
	do {                                                                      \
		size_t rem_ = pos < size ? size - pos : 0;                            \
		int n_      = snprintf(rem_ ? dst + pos : NULL, rem_, __VA_ARGS__);   \
		if (n_ < 0)                                                           \
			return -1;                                                        \
		pos += (size_t)n_;                                                    \
	} while (0)

int sms_bytes_vsnprintf(char* dst, size_t size, const char* fmt, va_list ap)
{
	size_t pos = 0;

	while (*fmt != '\0') {
		if (*fmt != '%') {
			put_literal(dst, size, &pos, *fmt++);
			continue;
		}
		if (fmt[1] == '%') {
			put_literal(dst, size, &pos, '%');
			fmt += 2;
			continue;
		}

		/* One conversion: copy it into spec with any '*' written out. */
		char spec[64];
		size_t n = 0;
		enum { LEN_NONE, LEN_HH, LEN_H, LEN_L, LEN_LL, LEN_J, LEN_Z, LEN_T, LEN_BIGL } len = LEN_NONE;
		const char* start = fmt;

		spec[n++] = *fmt++;
		while (*fmt != '\0' && strchr("-+ #0", *fmt) != NULL && n < 8)
			spec[n++] = *fmt++;
		if (*fmt == '*') {
			++fmt;
			n += (size_t)snprintf(spec + n, 16, "%d", va_arg(ap, int));
		} else {
			while (*fmt >= '0' && *fmt <= '9' && n < 24)
				spec[n++] = *fmt++;
		}
		if (*fmt == '.') {
			++fmt;
			if (*fmt == '*') {
				int precision = va_arg(ap, int);
				++fmt;
				if (precision >= 0)
					n += (size_t)snprintf(spec + n, 16, ".%d", precision);
			} else {
				spec[n++] = '.';
				while (*fmt >= '0' && *fmt <= '9' && n < 44)
					spec[n++] = *fmt++;
			}
		}
		switch (*fmt) {
		case 'h':
			len = LEN_H;
			if (fmt[1] == 'h') {
				len = LEN_HH;
				spec[n++] = *fmt++;
			}
			break;
		case 'l':
			len = LEN_L;
			if (fmt[1] == 'l') {
				len = LEN_LL;
				spec[n++] = *fmt++;
			}
			break;
		case 'j': len = LEN_J; break;
		case 'z': len = LEN_Z; break;
		case 't': len = LEN_T; break;
		case 'L': len = LEN_BIGL; break;
		default: break;
		}
		if (len != LEN_NONE)
			spec[n++] = *fmt++;
		char conv = *fmt;
		spec[n++] = conv;
		spec[n]   = '\0';

		switch (conv) {
		case 'd': case 'i':
			switch (len) {
			case LEN_L:  PUT_CONV(spec, va_arg(ap, long)); break;
			case LEN_LL: PUT_CONV(spec, va_arg(ap, long long)); break;
			case LEN_J:  PUT_CONV(spec, va_arg(ap, intmax_t)); break;
			case LEN_Z:  PUT_CONV(spec, va_arg(ap, size_t)); break;
			case LEN_T:  PUT_CONV(spec, va_arg(ap, ptrdiff_t)); break;
			default:     PUT_CONV(spec, va_arg(ap, int)); break;
			}
			break;
		case 'o': case 'u': case 'x': case 'X':
			switch (len) {
			case LEN_L:  PUT_CONV(spec, va_arg(ap, unsigned long)); break;
			case LEN_LL: PUT_CONV(spec, va_arg(ap, unsigned long long)); break;
			case LEN_J:  PUT_CONV(spec, va_arg(ap, uintmax_t)); break;
			case LEN_Z:  PUT_CONV(spec, va_arg(ap, size_t)); break;
			case LEN_T:  PUT_CONV(spec, va_arg(ap, ptrdiff_t)); break;
			default:     PUT_CONV(spec, va_arg(ap, unsigned int)); break;
			}
			break;
		case 'c':
			if (len == LEN_L)
				PUT_CONV(spec, va_arg(ap, wint_t));
			else
				PUT_CONV(spec, va_arg(ap, int));
			break;
		case 's':
			if (len == LEN_L)
				PUT_CONV(spec, va_arg(ap, wchar_t*));
			else
				PUT_CONV(spec, va_arg(ap, char*));
			break;
		case 'p':
			PUT_CONV(spec, va_arg(ap, void*));
			break;
		case 'a': case 'A': case 'e': case 'E': case 'f': case 'F': case 'g': case 'G':
			if (len == LEN_BIGL)
				PUT_CONV(spec, va_arg(ap, long double));
			else
				PUT_CONV(spec, va_arg(ap, double));
			break;
		default:
			/* Not a conversion this knows ("%n", "%1$d", a stray '%'): no
			 * argument is taken and the text is copied as it stands. */
			fmt = start;
			put_literal(dst, size, &pos, *fmt);
			break;
		}
		++fmt;
	}

	if (size != 0)
		dst[pos < size ? pos : size - 1] = '\0';
	return pos > (size_t)INT_MAX ? -1 : (int)pos;
}

#ifdef __ANDROID__
int __real_vsnprintf(char* dst, size_t size, const char* fmt, va_list ap);
int __real_vsprintf(char* dst, const char* fmt, va_list ap);

static int plain_ascii(const char* fmt)
{
	for (; *fmt != '\0'; ++fmt)
		if ((unsigned char)*fmt >= 0x80)
			return 0;
	return 1;
}

int __wrap_vsnprintf(char* dst, size_t size, const char* fmt, va_list ap)
{
	if (plain_ascii(fmt))
		return __real_vsnprintf(dst, size, fmt, ap);
	return sms_bytes_vsnprintf(dst, size, fmt, ap);
}

int __wrap_snprintf(char* dst, size_t size, const char* fmt, ...)
{
	va_list ap;
	va_start(ap, fmt);
	int r = __wrap_vsnprintf(dst, size, fmt, ap);
	va_end(ap);
	return r;
}

int __wrap_vsprintf(char* dst, const char* fmt, va_list ap)
{
	if (plain_ascii(fmt))
		return __real_vsprintf(dst, fmt, ap);
	return sms_bytes_vsnprintf(dst, INT_MAX, fmt, ap);
}

int __wrap_sprintf(char* dst, const char* fmt, ...)
{
	va_list ap;
	va_start(ap, fmt);
	int r = __wrap_vsprintf(dst, fmt, ap);
	va_end(ap);
	return r;
}
#endif
