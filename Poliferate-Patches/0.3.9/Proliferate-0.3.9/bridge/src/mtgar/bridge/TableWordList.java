// Proliferate bridge. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

/**
 * The words of TableChat, in a file of their own: rude words follow, nobody has to read them to work on the filter.
 * A word stands for itself and its plural; "word*" also begins longer words; "*word*" counts wherever it stands in a word.
 * In the sentences: ( | ) and ? as in a pattern, a space is a space.
 */
final class TableWordList {
    private TableWordList() {}

    /** Hate, and words that are only there to hurt: the line is not sent. */
    static final String[] NEVER = ("*nigger* *nigga* *niglet* niga *faggot* fag faggy faggit fagot phag phaggot dyke kike spic gook chink paki coon beaner raghead towelhead wetback "
            + "tranny trannies shemale retard retarded retardation mongoloid jewboy neger negre kanake schwuchtel maricon maricones viado "
            + "kys *killyourself* *killurself* *heilhitler* *siegheil* *gasthejews* "
            + "rape raped raping rapist slut slutty *cumslut* whore *whorebag* blowjob handjob deepthroat pedo pedophile paedo paedophile *childporn* doxx").split(" ");

    /** Ordinary words with the same letters, taken out before the lists are asked. */
    static final String[] FINE = ("snigger sniggers sniggered sniggering").split(" ");
    static final String[] FINE_SENTENCES = {"van dyke", "chinks? in", "spic and span", "maine coons?"};

    /** Swear words: with stars, the line goes out. */
    static final String[] STARS = ("*fuck* *phuck* fuk fuking fukin fuker fuq fck fcks fcking fcker fcked fkn fking *bitch* *asshole* *arsehole* *cocksuck* "
            + "shit shitty shittier shittiest shitting shithead shitheads shitshow shitstorm shitbag shitface shitfaced shithole shitload shitless shitpost shitposting shite "
            + "bullshit horseshit dipshit apeshit batshit holyshit dogshit cunt* dick dickhead* dickish cock pussy pussies wank wanker wanking twat tits titties titty cum cumming jizz dildo "
            + "puta puto hijoputa cabron cabrones fotze hurensohn hure wichser arschloch kurwa putain salope encule enculer connard connasse caralho").split(" ");

    private static final String YOUR = "(your|ur|yor|yo|you|u|u r)", YOU = "(you|u|ya)", MOM = "(mom|mum|mommy|mother|mama|family|parents|kids|children|wife|husband|daughter|sister)";

    /** Telling somebody to hurt themselves, threats about the real world, sexual harassment, hate: not sent. (Magic says "I kill you next turn" all evening: that stays.) */
    static final String[] SENTENCES = {
        "(kill|hang|neck|drown|unalive|off) " + YOUR + " ?self", "(kill|hang|neck|drown|unalive)" + YOUR + "self",
        "go (and )?(shoot|cut|hurt|harm|stab) " + YOUR + " ?self", "(should|please|pls|just) (shoot|harm|stab) " + YOUR + " ?self",
        "commit suicide", "end " + YOUR + " (own )?life(?! total)", "take " + YOUR + " own life", "(slit|slash|cut) " + YOUR + " (wrists?|throat)", "drink (some )?bleach",
        "(go|please|should) jump off (a|the) (bridge|building|roof|cliff)", "(world|everyone|everybody) (would|will|d|is)( be)? better( off)? without " + YOU,
        "(hope|wish) " + YOU + " (get|got|have|had) (cancer|aids)", "get cancer", "(hope|wish) " + YOU + " (die|died) (irl|in real life|in a (fire|car|crash)|in your sleep|of cancer)", "go die (irl|in a (fire|hole|ditch))",
        "(know|find out|found out|finding out|figure out) where " + YOU + " live", "(kill|hurt|stab|shoot|beat|punch|murder|strangle|choke) " + YOU + "( up)? (irl|in real life|in person|in your sleep)",
        "(kill|murder|hurt|rape) " + YOUR + " " + MOM + "(?! of runes)", "to " + YOUR + " (house|home|place) (and|to|ill|i will) (kill|beat|hurt|shoot|stab|burn|fuck|punch)", "burn( down)? " + YOUR + " house", "get " + YOU + " swatted", "dox " + YOU,
        "suck (on )?(my|a|his|this|these) (dick|cock|balls|nuts)", "(ride|lick|sit on|choke on|gag on|touch|eat) (my|this|a) (dick|cock|balls|pussy)", "lick my (ass|arse)", "sit on my face",
        "(show|send|flash)( me| us)?( some| your| ur| those)? (tits|titties|boobs|nudes?|pussy|ass pics?|feet pics?|dick pics?)", "dick pics?",
        "(i|id|ill|i would|i will|im gonna|i am gonna|im going to|wanna|want to) (fuck|bang) " + YOU + "(?! up| over| all| with)", "(fuck|fucked|fucking|bang|banged|banging) " + YOUR + " " + MOM,
        "how (big|long) is " + YOUR + " (dick|cock)", "(im|i am|you|u|are you|so|makes me) (so )?horny", "(have|want|having) sex with (me|you|u|your)", "(wanna|want to) have sex",
        "heil hitler", "sieg heil", "hitler (was right|did nothing wrong)", "gas the jews", "white supremacy", "kill all (the )?(jews|muslims|gays|women|trans|christians|arabs|asians|mexicans|immigrants)",
        "(fucking|dirty|filthy|stupid|disgusting) (jews?|muslims?|arabs?|mexicans?|gays?|trans|lesbians?|homos?)", "go back to (africa|mexico|china|india|" + YOUR + " (own )?country)", "(get back (in|to)|belongs? in) the kitchen",
        "(thats|that is|this is|its|youre|ur|you are) (so |fucking |such a |a )?gay",
    };
}
