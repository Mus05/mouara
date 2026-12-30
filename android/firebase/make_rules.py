"""Writes database.rules.json, the only thing that guards accounts and gangs (there is no server of our own).

    python make_rules.py

Switches set by hand in the Firebase console, at the top of the database, for the day somebody abuses the free plan:
    locked: true    no new gangs
    full: true      no new accounts are saved, and no new pictures and voice notes; whatever is there goes on

Rules cannot share pieces, so the pieces are put together here. The places are those of account/Account.kt and Keeper.kt,
geng/GengClient.kt (At), Chat.kt, Lists.kt and JamSession.kt. A right given higher up cannot be taken back further down: that is why nothing is allowed at
the top, and why each place says for itself who may do what.
"""
import json
import pathlib

IN = "auth != null && root.child('members/' + $g + '/' + auth.uid).exists()"
ROLE = "root.child('members/' + $g + '/' + auth.uid + '/role').val()"
RUNS = f"(auth != null && ({ROLE} === 'owner' || {ROLE} === 'admin'))"
# Somebody who really is in a gang ("mine" can only be written by members). Without this, anyone who gets hold of the APK
# could make an account and fill the database.
BELONGS = "root.child('mine/' + auth.uid).exists()"
SELF = "auth != null && auth.uid === $u"
GONE = "!newData.exists()"
PAIR = f"auth != null && {BELONGS} && ($pair.beginsWith(auth.uid + '_') || $pair.endsWith('_' + auth.uid))"
JAM = "auth != null && root.child('jams/' + $g + '/' + $h + '/people/' + auth.uid).exists()"

# The owner ends the gang: everything of it goes in one go, together with the gang itself.
ENDS = "(auth != null && !newData.exists() && root.child('gangs/' + $g + '/owner').val() === auth.uid && !newData.root().child('gangs/' + $g).exists())"

# What one person keeps in a gang: written by them while they are in, taken away by them or by whoever runs the gang.
OWN = f"({SELF} && ({GONE} || root.child('members/' + $g + '/' + $u).exists() || newData.root().child('members/' + $g + '/' + $u).exists())) || ({GONE} && {RUNS})"


def said(may, runs=None):
    """A message: new ones under one's own name, old ones only by who wrote them; whoever runs the gang may delete."""
    w = f"({may}) && ((!data.exists() && newData.child('by').val() === auth.uid) || (data.child('by').val() === auth.uid && ({GONE} || newData.child('by').val() === auth.uid)))"
    return w + (f" || ({GONE} && {runs})" if runs else "")


MESSAGE = "newData.hasChildren(['by', 'at']) && newData.child('at').val() <= now && (!newData.child('text').exists() || (newData.child('text').isString() && newData.child('text').val().length <= 2000))"
MEDIA = "newData.child('data').isString() && newData.child('data').val().length <= 600000"
# A new picture or voice note has to be counted in the same breath ("quota"), each one by itself.
COUNTED = "(data.exists() || (root.child('full').val() !== true && newData.root().child('quota/' + auth.uid + '/key').val() === $m && root.child('quota/' + auth.uid + '/key').val() !== $m))"
A_DAY = 40  # Room.A_DAY
ROOM = 700000  # Pack.ROOM
COPY = 200000  # Copies.ROOM
QUEUE = 40000  # Phones.QUEUE
SAVED = "root.child('saves/' + $u + '/now').exists()"  # there is a library to go with it: nothing is kept for made-up accounts
PERSON = "newData.child('name').isString() && newData.child('name').val().length <= 40 && (!newData.child('photo').exists() || newData.child('photo').val().length <= 60000) && (!newData.child('bio').exists() || newData.child('bio').val().length <= 120)"
DAY = "(now - now % 86400000)"

rules = {
    ".read": False,
    ".write": False,
    "gangs": {"$g": {
        ".read": IN,
        # "locked": true at the top of the database (set by hand in the console) stops new gangs from being made.
        ".write": "auth != null && ((!data.exists() && root.child('locked').val() !== true && newData.child('owner').val() === auth.uid) || (data.child('owner').val() === auth.uid && (!newData.exists() || newData.child('owner').val() === auth.uid"
            # handed over: to somebody who is in, who becomes the owner there too, while this one stops being it
            " || (root.child('members/' + $g + '/' + newData.child('owner').val()).exists() && newData.root().child('members/' + $g + '/' + newData.child('owner').val() + '/role').val() === 'owner' && newData.root().child('members/' + $g + '/' + auth.uid + '/role').val() === 'admin'))))",
        ".validate": "newData.child('name').isString() && newData.child('name').val().length <= 60",
    }},
    "members": {"$g": {
        ".read": IN, ".write": ENDS,
        "$u": {
            ".write": " || ".join([
                # with the code, as an ordinary member, unless taken out before
                f"({SELF} && !data.exists() && newData.child('role').val() === 'member' && newData.child('code').val() === root.child('codes/' + $g).val() && !root.child('banned/' + $g + '/' + $u).exists())",
                # whoever makes the gang
                f"({SELF} && !root.child('gangs/' + $g).exists() && newData.root().child('gangs/' + $g + '/owner').val() === auth.uid)",
                # leaving; the owner stays
                f"({SELF} && {GONE} && data.child('role').val() !== 'owner')",
                # nobody touches the owner, and nobody becomes one
                f"({RUNS} && data.exists() && data.child('role').val() !== 'owner' && ({GONE} || newData.child('role').val() === 'member' || newData.child('role').val() === 'admin'))",
                # except when the owner hands the gang over: both sides change together
                "(auth != null && data.exists() && root.child('gangs/' + $g + '/owner').val() === auth.uid && newData.root().child('gangs/' + $g + '/owner').val() === $u && newData.child('role').val() === 'owner')",
                f"({SELF} && data.child('role').val() === 'owner' && newData.child('role').val() === 'admin' && newData.root().child('gangs/' + $g + '/owner').exists() && newData.root().child('gangs/' + $g + '/owner').val() !== auth.uid)",
            ]),
        },
    }},
    "people": {"$g": {".read": IN, ".write": ENDS, "$u": {".write": OWN, ".validate": PERSON}}},
    "codes": {"$g": {".read": IN, ".write": f"{ENDS} || {RUNS} || (auth != null && !root.child('gangs/' + $g).exists() && newData.root().child('gangs/' + $g + '/owner').val() === auth.uid)", ".validate": "newData.isString() && newData.val().length === 8"}},
    # Can be read by whoever knows the code, but never listed.
    "invites": {"$code": {
        ".read": "auth != null",
        ".write": "auth != null && ((!data.exists() && newData.root().child('codes/' + newData.child('gang').val()).val() === $code && newData.root().child('members/' + newData.child('gang').val() + '/' + auth.uid + '/role').val().matches(/^(owner|admin)$/)) || (data.exists() && !newData.exists() && root.child('members/' + data.child('gang').val() + '/' + auth.uid + '/role').val().matches(/^(owner|admin)$/)))",
    }},
    "mine": {"$u": {".read": SELF, "$g": {".write": f"({SELF} && ({GONE} || newData.root().child('members/' + $g + '/' + $u).exists())) || ({GONE} && {RUNS})"}}},
    "banned": {"$g": {".read": RUNS, ".write": RUNS}},
    "channels": {"$g": {".read": IN, ".write": ENDS, "$c": {".write": f"{RUNS} || (auth != null && !root.child('gangs/' + $g).exists() && newData.root().child('gangs/' + $g + '/owner').val() === auth.uid)", ".validate": "newData.child('name').isString() && newData.child('name').val().length <= 40"}}},
    "live": {"$g": {".read": IN, ".write": ENDS, "$u": {".write": OWN}}},

    # ---- listening together. Who may change the song is agreed between the apps; the rules see to it that only people in
    # the session touch it, so that the music goes on when the host's phone has no line for a moment.
    "jams": {"$g": {".read": IN, ".write": ENDS, "$h": {
        ".write": "auth != null && auth.uid === $h && root.child('members/' + $g + '/' + $h).exists()",
        "now": {".write": JAM},
        # Songs are added under one's own name, and keep it when they are moved.
        "queue": {"$k": {".write": f"{JAM} && ({GONE} || (data.exists() ? newData.child('by').val() === data.child('by').val() : newData.child('by').val() === auth.uid))"}},
        "votes": {"$e": {"$u": {".write": f"{SELF} && {JAM}"}}},
        "cheers": {"$k": {".write": f"{JAM} && !data.exists() && newData.child('by').val() === auth.uid", ".validate": "newData.child('what').isString() && newData.child('what').val().length <= 16"}},
        # 4.1: what makes a session more than a queue. "set", "quiz" and "count" are the host's alone (the rule above).
        "hearts": {"$k": {"$u": {".write": f"{SELF} && {JAM}"}}}, "picks": {"$e": {"$u": {".write": f"{SELF} && {JAM}", ".validate": "newData.isNumber()"}}}, "answers": {"$n": {"$u": {".write": f"{SELF} && {JAM} && !data.exists()", ".validate": "newData.isNumber()"}}},
        "sync": {"$u": {".write": f"{SELF} && {JAM}", ".validate": "newData.isNumber()"}}, "turn": {".write": JAM}, "pick": {".write": JAM},
        "talk": {"$k": {".write": f"{JAM} && !data.exists() && newData.child('by').val() === auth.uid", ".validate": "newData.child('text').isString() && newData.child('text').val().length <= 200"}},
        "people": {"$u": {".write": f"{SELF} && ({GONE} || (root.child('members/' + $g + '/' + $u).exists() && (root.child('live/' + $g + '/' + $h + '/door').val() === 'open' || root.child('asks/' + $g + '/' + $h + '/' + $u).val() === 'yes')))"}},
    }}},
    "asks": {"$g": {".write": ENDS, "$h": {
        ".read": "auth != null && auth.uid === $h",
        "$u": {
            ".read": SELF,
            ".write": f"(auth != null && auth.uid === $h) || ({SELF} && ({GONE} || (newData.val() === '?' && root.child('members/' + $g + '/' + $u).exists())))",
        },
    }}},

    # ---- the gang's other things (4.1). Each belongs to whoever made it; whoever runs the gang may take it away.
    "moments": {"$g": {".write": ENDS, "$s": {".read": IN, "$m": {".write": said(IN, RUNS), ".validate": "newData.child('what').isString() && newData.child('what').val().length <= 16 && newData.child('pos').isNumber()"}}}},
    "plans": {"$g": {".read": IN, ".write": ENDS, "$m": {".write": said(IN, RUNS), ".validate": "newData.child('title').isString() && newData.child('title').val().length <= 80 && newData.child('time').isNumber()",
        "yes": {"$u": {".write": f"{SELF} && {IN}"}}}}},
    "status": {"$g": {".read": IN, ".write": ENDS, "$u": {".write": OWN, ".validate": "newData.child('text').isString() && newData.child('text').val().length <= 80 && newData.child('at').val() <= now"}}},
    "daily": {"$g": {".read": IN, ".write": ENDS, "$m": {".write": said(IN, RUNS), ".validate": "$m.matches(/^[0-9]{8}$/) && (!newData.child('note').exists() || newData.child('note').val().length <= 120)"}}},
    # Told to whoever runs the gang, and to nobody else.
    "reports": {"$g": {".read": RUNS, ".write": ENDS, "$m": {".write": f"({IN} && !data.exists() && newData.child('by').val() === auth.uid) || ({GONE} && {RUNS})", ".validate": "newData.child('text').isString() && newData.child('text').val().length <= 300"}}},
    "reads": {"$g": {".write": ENDS, "$c": {".read": IN, "$u": {".write": f"{SELF} && ({GONE} || {IN})", ".validate": "newData.val() <= now"}}}},
    "dmReads": {"$pair": {".read": PAIR, "$u": {".write": f"{SELF} && {PAIR}", ".validate": "newData.val() <= now"}}},

    # ---- talking
    "chat": {"$g": {".write": ENDS, "$c": {".read": IN, "$m": {".write": said(f"{IN} && (root.child('channels/' + $g + '/' + $c + '/only').val() !== true || {RUNS})", RUNS), ".validate": MESSAGE}}}},
    "reacts": {"$g": {".write": ENDS, "$c": {".read": IN, "$m": {"$e": {"$u": {".write": f"{SELF} && {IN}"}}}}}},
    "media": {"$g": {".write": ENDS, "$c": {"$m": {".read": IN, ".write": f"({said(IN, RUNS)}) && ({GONE} || {COUNTED})", ".validate": MEDIA}}}},
    "typing": {"$g": {".write": ENDS, "$c": {".read": IN, "$u": {".write": f"{SELF} && ({GONE} || {IN})"}}}},
    "last": {"$g": {".read": IN, ".write": ENDS, "$c": {".write": f"{IN} && newData.child('by').val() === auth.uid"}}},
    # What is pinned must have been said, by that person and in those words.
    "pins": {"$g": {".write": ENDS, "$c": {".read": IN, "$m": {".write": IN, ".validate": "newData.child('by').val() === root.child('chat/' + $g + '/' + $c + '/' + $m + '/by').val() && newData.child('text').val() === root.child('chat/' + $g + '/' + $c + '/' + $m + '/text').val()"}}}},
    "seen": {"$u": {".read": SELF, ".write": f"{SELF} && ({GONE} || {BELONGS})"}},
    "dms": {"$pair": {".read": PAIR, "$m": {".write": said(PAIR), ".validate": MESSAGE}}},
    "dmReacts": {"$pair": {".read": PAIR, "$m": {"$e": {"$u": {".write": f"{SELF} && {PAIR}"}}}}},
    "dmMedia": {"$pair": {"$m": {".read": PAIR, ".write": f"({said(PAIR)}) && ({GONE} || {COUNTED})", ".validate": MEDIA}}},
    # When the day began, how many were sent on it, and which was the last: one more each time, and only so many.
    "quota": {"$u": {
        ".read": SELF, ".write": f"{SELF} && ({GONE} || {BELONGS})",
        ".validate": f"newData.child('day').val() === {DAY} && newData.child('used').val() <= {A_DAY} && newData.child('key').isString() && newData.child('used').val() === (data.child('day').val() === {DAY} ? data.child('used').val() + 1 : 1)",
    }},
    "dmTyping": {"$pair": {".read": PAIR, "$u": {".write": f"{SELF} && {PAIR}"}}},
    "dmLast": {"$u": {".read": SELF, ".write": f"{SELF} && {GONE}", "$o": {".write": f"auth != null && {BELONGS} && (auth.uid === $u || auth.uid === $o) && newData.child('by').val() === auth.uid"}}},
    "myMedia": {"$u": {".read": SELF, ".write": f"{SELF} && ({GONE} || {BELONGS})"}},

    # ---- playlists and taste
    "lists": {"$g": {".read": IN, ".write": ENDS, "$u": {".write": OWN}}},
    "listSongs": {"$g": {".read": IN, ".write": ENDS, "$u": {".write": OWN}}},
    "together": {"$g": {".read": IN, ".write": ENDS, "$p": {".write": f"({IN} && ((!data.exists() && newData.child('by').val() === auth.uid) || data.child('by').val() === auth.uid)) || {RUNS}"}}},
    "togetherSongs": {"$g": {".read": IN, ".write": ENDS, "$p": {".write": f"{GONE} && ({RUNS} || (auth != null && root.child('together/' + $g + '/' + $p + '/by').val() === auth.uid))", "$k": {".write": f"{IN} && ({GONE} || newData.child('by').val() === auth.uid)"}}}},
    "taste": {"$g": {".read": IN, ".write": ENDS, "$u": {".write": OWN}}},

    # ---- accounts
    "users": {"$u": {".read": SELF, ".write": SELF, ".validate": PERSON}},
    # The phones of an account, and the queue each of them left. A phone is asked to leave with "out"; it does so by itself.
    "devices": {"$u": {".read": SELF, ".write": f"{SELF} && {GONE}", "$d": {
        ".write": SELF,
        "name": {".validate": "newData.isString() && newData.val().length <= 40"}, "at": {".validate": "newData.isNumber()"}, "app": {".validate": "newData.isNumber()"}, "out": {".validate": "newData.isBoolean()"},
        "play": {"at": {".validate": "newData.isNumber()"}, "pos": {".validate": "newData.isNumber()"}, "title": {".validate": "newData.isString() && newData.val().length <= 120"}, "artist": {".validate": "newData.isString() && newData.val().length <= 120"}, "$other": {".validate": False}},
        "$other": {".validate": False},
    }}},
    "queues": {"$u": {".read": SELF, ".write": f"{SELF} && {GONE}", "$d": {".write": f"{SELF} && ({GONE} || {SAVED})", ".validate": f"newData.isString() && newData.val().length <= {QUEUE} && root.child('devices/' + $u + '/' + $d).exists()"}}},
    # Three older copies, each in a place of its own.
    "copies": {"$u": {".read": SELF, "$s": {".write": f"{SELF} && ({GONE} || ({SAVED} && root.child('full').val() !== true))", ".validate": f"$s.matches(/^[abc]$/) && newData.isString() && newData.val().length <= {COPY}"}}},
    "copiesAt": {"$u": {".read": SELF, "$s": {".write": f"{SELF} && ({GONE} || {SAVED})", ".validate": "$s.matches(/^[abc]$/) && newData.child('at').val() === now && (!newData.child('phone').exists() || newData.child('phone').val().length <= 40)",
        "at": {}, "phone": {}, "songs": {".validate": "newData.isNumber()"}, "lists": {".validate": "newData.isNumber()"}, "$other": {".validate": False}}}},
    # The saved library. Only the next number is taken: a phone that has not read the newest one is refused (Keeper.sync).
    "saves": {"$u": {
        ".read": SELF,
        "now": {
            ".write": f"{SELF} && ({GONE} || (newData.child('rev').val() === (data.exists() ? data.child('rev').val() + 1 : 1) && (data.exists() || root.child('full').val() !== true)))",
            ".validate": f"newData.hasChildren(['rev', 'at', 'data']) && newData.child('at').val() === now && newData.child('data').isString() && newData.child('data').val().length <= {ROOM} && (!newData.child('phone').exists() || newData.child('phone').val().length <= 40)",
            "rev": {}, "at": {}, "data": {}, "phone": {}, "app": {".validate": "newData.isNumber()"}, "$other": {".validate": False},
        },
    }},
}


def plain(x):
    """The rules language has no newData.root(): climb there, from however deep this rule stands."""
    def walk(node, depth):
        out = {}
        for k, v in node.items():
            if isinstance(v, dict):
                out[k] = walk(v, depth + 1)
            elif isinstance(v, str):
                out[k] = v.replace("newData.root()", "newData" + ".parent()" * depth)
            else:
                out[k] = v
        return out
    return walk(x, 0)


if __name__ == "__main__":
    here = pathlib.Path(__file__).parent
    (here / "database.rules.json").write_text(json.dumps({"rules": plain(rules)}, indent=2, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")
    print("database.rules.json written")
