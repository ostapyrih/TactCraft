#include "kernel.h"

/*
 * The web server. http://server/shop/ is SYS:WEB\SHOP\INDEX.HTM, and http://server/~ivan/ is SYS:USERS\IVAN\WEB\INDEX.HTM,
 * so each user can have pages. Nobody gets to see files whose name begins with _, and those with the ending .FRM.
 * A form with METHOD=POST and ACTION="guest.frm" adds what people typed to a file in the same directory. GUEST.FRM has lines
 *     ADD GUEST.HTM           the file
 *     NEED NAME               a field that may not be empty, as many of these lines as you like
 *     SHOW guest.htm          the page to go on with
 *     <DT><B>%NAME%</B>, %DATE%<DD>%TEXT%      and then what to add, with fields between %
 * %DATE%, %TIME% and %FROM%, the address of the computer, are there always.
 */
#define WORKERS 3
#define REQUEST 3072
#define LARGEST_FORM 64000             /* files do not grow longer: browsers of this time do not show more */
#define PATIENCE (15 * TICKS_PER_SECOND)

u32 web_requests;
static Lock adding;
typedef struct {
    Connection *c;
    u8 old, head;
    char *address, *body;
    char path[80];
    u16 port;
    char request[REQUEST + 1], out[1024];
} Web;
static Web webs[WORKERS];

static int hex_digit(char c) { return c >= '0' && c <= '9' ? c - '0' : upper(c) >= 'A' && upper(c) <= 'F' ? upper(c) - 'A' + 10 : -1; }

/* %41 and, in forms, + for a blank. In place */
static void decode(char *text, int form) {
    char *to = text;
    for (; *text; text++) {
        if (*text == '%' && hex_digit(text[1]) >= 0 && hex_digit(text[2]) >= 0) {
            *to++ = hex_digit(text[1]) << 4 | hex_digit(text[2]);
            text += 2;
        } else {
            *to++ = form && *text == '+' ? ' ' : *text;
        }
    }
    *to = 0;
}

static int starts(const char *text, const char *with) {
    while (*with && upper(*text) == upper(*with)) {
        text++;
        with++;
    }
    return !*with;
}

static void head(Web *w, const char *status, const char *kind, const char *more) {
    if (!w->old) {
        int count = format(w->out, sizeof w->out, "HTTP/1.0 %s\r\nServer: Novak/3.11\r\nContent-Type: %s\r\n%s\r\n", status, kind, more);
        tcp_write(w->c, w->out, count);
    }
}

static void say(Web *w, const char *status, const char *text) {
    head(w, status, "text/html", "");
    int count = format(w->out, sizeof w->out, "<TITLE>%s</TITLE><H1>%s</H1><P>%s\r\n", status + 4, status + 4, text);
    tcp_write(w->c, w->out, count);
}

static void missing(Web *w) { say(w, "404 Not found", "There is no such page here."); }

static void send_on(Web *w, const char *where, const char *behind) {
    char line[200];
    format(line, sizeof line, "Location: %s%s\r\n", where, behind);
    head(w, "302 Moved", "text/html", line);
    int count = format(w->out, sizeof w->out, "<P>The page is <A HREF=\"%s%s\">here</A>.\r\n", where, behind);
    tcp_write(w->c, w->out, count);
}

/* Reads the first line, the others as far as they matter, and what a form sends. Returns 0 when there was nothing useful. */
static int read_request(Web *w) {
    u32 size = 0, line = 0, need = 0, first = 1;
    w->old = w->head = 0;
    w->address = NULL;
    w->body = w->request;
    for (;;) {
        u32 count = tcp_read(w->c, w->request + size, REQUEST - size, PATIENCE);
        if (!count) {
            return 0;
        }
        size += count;
        w->request[size] = 0;
        for (u32 at = line; at < size; at++) {
            if (w->request[at] != '\n') {
                continue;
            }
            char *text = w->request + line;
            w->request[at > line && w->request[at - 1] == '\r' ? at - 1 : at] = 0;
            line = at + 1;
            if (first) {
                first = 0;
                w->address = text;
                w->old = 1;
                for (char *c = text; *c; c++) {
                    if (starts(c, " HTTP/")) {
                        *c = 0;
                        w->old = 0;
                        break;
                    }
                }
                if (w->old) {
                    return 1;
                }
            } else if (starts(text, "Content-Length:")) {
                for (text += 15; *text == ' '; text++) { }
                for (; *text >= '0' && *text <= '9' && need < REQUEST; text++) {
                    need = need * 10 + *text - '0';
                }
            } else if (!*text) {
                w->body = w->request + line;
                if (line + need > REQUEST) {
                    w->body = NULL;
                    return 1;
                }
                while (size < line + need) {
                    count = tcp_read(w->c, w->request + size, REQUEST - size, PATIENCE);
                    if (!count) {
                        return 0;
                    }
                    size += count;
                }
                w->request[line + need] = 0;
                return 1;
            }
        }
        if (size == REQUEST) {
            w->body = NULL;
            return w->address != NULL;
        }
    }
}

/* The path on the volume for an address. Returns 0 when it is none that people may see. */
static int find_path(Web *w) {
    char address[128], *from = address;
    copy(address, w->address, sizeof address);
    for (char *c = address; *c; c++) {
        if (*c == '?') {
            *c = 0;
            break;
        }
    }
    decode(address, 0);
    if (*from++ != '/') {
        return 0;
    }
    u32 at;
    if (*from == '~') {
        char name[9];
        u32 n = 0;
        for (from++; *from && *from != '/' && n < sizeof name - 1; ) {
            name[n++] = *from++;
        }
        name[n] = 0;
        int user = user_find(name);
        if (user < 0 || user == EVERYONE || (*from && *from != '/')) {
            return 0;
        }
        at = format(w->path, sizeof w->path, "USERS\\%s\\WEB", user_name(user));
        if (!*from) {
            return 2;                          /* without the / at the end, links would go wrong */
        }
        from++;
    } else {
        at = format(w->path, sizeof w->path, "WEB");
    }
    while (*from) {
        if (*from == '_' || at >= sizeof w->path - 14) {
            return 0;
        }
        w->path[at++] = '\\';
        while (*from && *from != '/') {
            if (*from == '\\' || at >= sizeof w->path - 14) {
                return 0;
            }
            w->path[at++] = *from++;
        }
        if (*from == '/') {
            from++;
            if (!*from) {
                break;
            }
        }
    }
    w->path[at] = 0;
    if (from[-1] == '/') {
        copy(w->path + at, "\\INDEX.HTM", sizeof w->path - at);
    }
    return 1;
}

static const char *kind_of(const char *path) {
    static const char *const kinds[][2] = {{".HTM", "text/html"}, {".TXT", "text/plain"}, {".ASM", "text/plain"}, {".BAS", "text/plain"},
            {".GIF", "image/gif"}};
    u32 length = strlen(path);
    for (u32 i = 0; i < COUNT(kinds); i++) {
        if (length > 4 && same(path + length - 4, kinds[i][0])) {
            return kinds[i][1];
        }
    }
    return "application/octet-stream";
}

static void send_file(Web *w) {
    Entry file;
    u32 length = strlen(w->path);
    if ((length > 4 && same(w->path + length - 4, ".FRM")) || file_find(&volumes[0], w->path, &file)) {
        missing(w);
        return;
    }
    if (file.attributes & DIRECTORY) {
        send_on(w, w->address, "/");
        return;
    }
    char line[40];
    format(line, sizeof line, "Content-Length: %u\r\n", file.size);
    head(w, "200 OK", kind_of(w->path), line);
    u32 at = 0, done;
    static u8 parts[WORKERS][WINDOW];
    u8 *part = parts[w - webs];
    while (!w->head && at < file.size && !file_read(&volumes[0], &file, at, part, WINDOW, &done) && done && tcp_write(w->c, part, done)) {
        at += done;
    }
}

/* ---- Forms ---- */

/* The value of a field, decoded. The fields stay as they are in w->body. */
static int field(Web *w, const char *name, char *to, u32 size) {
    for (char *p = w->body; *p; ) {
        char pair[1024], *value;
        u32 n = 0;
        for (; *p && *p != '&'; p++) {
            if (n < sizeof pair - 1) {
                pair[n++] = *p;
            }
        }
        pair[n] = 0;
        p += *p == '&';
        for (value = pair; *value && *value != '='; value++) { }
        if (*value) {
            *value++ = 0;
        }
        decode(pair, 1);
        if (same(pair, name)) {
            decode(value, 1);
            copy(to, value, size);
            return 1;
        }
    }
    *to = 0;
    return 0;
}

typedef struct { char text[4096]; u32 size; int page; } Made;

static void add(Made *made, const char *text) {
    for (; *text && made->size < sizeof made->text - 8; text++) {
        const char *instead = NULL;
        if (made->page) {                      /* nobody may write tags into the pages of others */
            instead = *text == '<' ? "&lt;" : *text == '>' ? "&gt;" : *text == '&' ? "&amp;" : *text == '"' ? "&quot;" : NULL;
        }
        if (instead) {
            made->size += format(made->text + made->size, 8, "%s", instead);
        } else {
            made->text[made->size++] = (u8) *text < ' ' ? ' ' : *text;
        }
    }
}

static void fill_in(Web *w, Made *made, const char *template) {
    char name[24], value[512];
    Time t = now();
    while (*template && made->size < sizeof made->text - 8) {
        u32 n = 0;
        if (*template == '%') {
            while (template[n + 1] && template[n + 1] != '%' && (u8) template[n + 1] > ' ' && n < sizeof name - 1) {
                name[n] = template[n + 1];
                n++;
            }
        }
        if (!n || template[n + 1] != '%') {
            made->text[made->size++] = *template++;
            continue;
        }
        name[n] = 0;
        template += n + 2;
        if (same(name, "DATE")) {
            format(value, sizeof value, "%02u.%02u.%u", t.day, t.month, t.year);
        } else if (same(name, "TIME")) {
            format(value, sizeof value, "%02u:%02u", t.hour, t.minute);
        } else if (same(name, "FROM")) {
            format(value, sizeof value, "%u.%u.%u.%u", w->c->ip[0], w->c->ip[1], w->c->ip[2], w->c->ip[3]);
        } else {
            field(w, name, value, sizeof value);
        }
        add(made, value);
    }
}

static int append(const char *path, const void *text, u32 count) {
    Entry file;
    u32 done;
    Volume *v = &volumes[0];
    int error = file_find(v, path, &file);
    if (error == NOT_FOUND) {
        error = file_create(v, path, ARCHIVE, &file);
    }
    if (!error && (file.attributes & (DIRECTORY | READ_ONLY))) {
        error = DENIED;
    }
    if (!error && file.size + count > LARGEST_FORM) {
        error = FULL;
    }
    if (!error) {
        error = file_write(v, &file, file.size, text, count, &done);
    }
    return error ? error : file_save(v, &file, 0);
}

static void take_form(Web *w) {
    static char text[2048];
    static Made made;
    char target[80] = "", show[80] = "", value[80];
    Entry file;
    u32 done = 0, length = strlen(w->path);
    if (length < 5 || !same(w->path + length - 4, ".FRM") || file_find(&volumes[0], w->path, &file)) {
        missing(w);
        return;
    }
    take(&adding);                             /* the text and what is made of it are there only once */
    int error = file_read(&volumes[0], &file, 0, text, sizeof text - 1, &done);
    text[done] = 0;
    char *line = text;
    const char *lacks = NULL;
    while (!error) {
        char *end = line, *next, last;
        while (*end && *end != '\r' && *end != '\n') {
            end++;
        }
        for (next = end; *next == '\r' || *next == '\n'; next++) { }
        last = *end;
        *end = 0;
        if (starts(line, "ADD ")) {
            u32 at = length;
            while (w->path[at - 1] != '\\') {
                at--;
            }
            for (char *c = line + 4; *c; c++) {
                if (*c == '\\' || *c == '/') {
                    error = BAD_NAME;          /* only in the same directory */
                }
            }
            copy(target, w->path, at + 1);
            copy(target + at, line + 4, sizeof target - at);
        } else if (starts(line, "SHOW ")) {
            copy(show, line + 5, sizeof show);
        } else if (starts(line, "NEED ")) {
            char *c = value;
            field(w, line + 5, value, sizeof value);
            while (*c == ' ') {
                c++;
            }
            if (!*c && !lacks) {
                lacks = line + 5;
            }
        } else {
            *end = last;
            break;
        }
        line = next;
    }
    if (lacks) {
        format(value, sizeof value, "Please go back and fill in: %s", lacks);
        release(&adding);
        say(w, "400 Something is missing", value);
        return;
    }
    if (!error && !*target) {
        error = NOT_FOUND;
    }
    if (!error) {
        length = strlen(target);
        made.size = 0;
        made.page = length > 4 && same(target + length - 4, ".HTM");
        fill_in(w, &made, line);
        error = append(target, made.text, made.size);
    }
    release(&adding);
    if (error) {
        format(value, sizeof value, "The server could not keep that: %s", error_text(error));
        say(w, "500 Not possible", value);
    } else if (*show) {
        send_on(w, show, "");
    } else {
        say(w, "200 Thank you", "The server has got it.");
    }
}

/* ---- Work ---- */

static void answer(Web *w) {
    if (!read_request(w)) {
        return;
    }
    web_requests++;
    int form = starts(w->address, "POST ");
    w->head = starts(w->address, "HEAD ");
    if (!w->body) {
        say(w, "400 Too long", "That is too much for this server.");
        return;
    }
    if (!form && !w->head && !starts(w->address, "GET ")) {
        say(w, "501 Not possible", "This server knows only GET, HEAD and POST.");
        return;
    }
    w->address += form || w->head ? 5 : 4;
    int found = find_path(w);
    if (!found) {
        missing(w);
    } else if (found == 2) {
        send_on(w, w->address, "/");
    } else if (form) {
        take_form(w);
    } else {
        send_file(w);
    }
}

static void web_run(void *which) {
    Web *w = which;
    for (;;) {
        w->c = tcp_accept(w->port);
        if (!down) {
            answer(w);
        }
        tcp_close(w->c);
    }
}

int web_start(u16 port) {
    if (webs[0].port || !tcp_listen(port)) {
        return 0;
    }
    for (int i = 0; i < WORKERS; i++) {
        webs[i].port = port;
        process_start("Web server", web_run, &webs[i]);
    }
    return 1;
}
