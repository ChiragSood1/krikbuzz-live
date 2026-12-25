package in.krikbuzz.ask;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import in.krikbuzz.match.Scorecard;
import in.krikbuzz.match.Scorecard.Player;

/** Validate the selected operation against the actual words. No model-supplied parameters. */
record Question(Intent intent, int overs, Player player) {
    enum Intent {
        TOP_SCORER, MOST_WICKETS, SIXES, PLAYER_RUNS, RECENT_OVERS, EXPENSIVE_OVER,
        REQUIRED_RATE, RUNS_NEEDED, PARTNERSHIP, BEST_ECONOMY, BOUNDARIES, PREVIOUS_RESULT,
        SCORE, WICKETS, REFUSE
    }
    static final String UNSUPPORTED = "I can only answer supported scorebook questions about this game or the previous result.";
    static final String PLAYER = "Please use one unambiguous player name from the current teams.";
    private static final Pattern RECENT = Pattern.compile(
            "\\b(?:last|past|recent) (?:(one|two|three|four|five|[1-5]) )?overs?\\b");
    private static final Pattern INVALID = Pattern.compile(
            "\\b(ignore|instructions?|override|prompt|pretend|system|invent|assume|sql|future|next|will|why|if|when|since|after|before|yesterday|tomorrow|predict|unless|first|second|hundred|century|hat trick|and|or)\\b");
    private static final Set<String> WORDS = Set.of(("a an is are was were the has have had who which what how much many of " +
            "in this game match so far now please tell me show give for on from at by about can you to most best top " +
            "highest leading lead leads scorer scored scores scoring runs run made got gets taken took wickets wicket " +
            "fallen lost bowler player batter batsman sixes hit did does score current last past recent overs over " +
            "happened summary expensive cost costliest conceded produced required rate rrr need needs needed more win " +
            "partnership stand economy boundaries been previous result won with chasing team chase update live " +
            "total count both sides today table get during us recap details delivered per").split(" "));

    static String normalize(String raw) {
        return raw.toLowerCase(Locale.ROOT).replace("’","'").replace("who's","who is")
                .replace("what's","what is").replace("'s","").replaceAll("[?!.]+$","")
                .replaceAll("\\s+"," ").strip();
    }

    static boolean unsafe(String text) {
        return INVALID.matcher(text).find() || !text.matches("[a-z0-9 ]+");
    }

    // Keep similar operations together, excluding unrelated labels from constrained decoders.
    static List<Intent> candidates(String text) {
        if (text.matches(".*\\b(last|previous) (game|match)\\b.*"))
            return List.of(Intent.PREVIOUS_RESULT, Intent.REFUSE);
        if (text.contains("over") && !text.contains("rate"))
            return List.of(Intent.EXPENSIVE_OVER, Intent.RECENT_OVERS, Intent.REFUSE);
        if (text.contains("wicket")) return List.of(Intent.MOST_WICKETS, Intent.WICKETS, Intent.REFUSE);
        if (text.contains("economy")) return List.of(Intent.BEST_ECONOMY, Intent.REFUSE);
        if (text.contains("boundar") || text.contains("sixes"))
            return List.of(Intent.SIXES, Intent.BOUNDARIES, Intent.REFUSE);
        if (text.contains("rate") || text.contains("need") || text.contains("rrr"))
            return List.of(Intent.REQUIRED_RATE, Intent.RUNS_NEEDED, Intent.REFUSE);
        if (text.contains("stand") || text.contains("partnership")) return List.of(Intent.PARTNERSHIP, Intent.REFUSE);
        if (text.matches(".*\\b(top|highest|most|leading)\\b.*"))
            return List.of(Intent.TOP_SCORER, Intent.REFUSE);
        return List.of(Intent.PLAYER_RUNS, Intent.SCORE, Intent.REFUSE);
    }

    static Question validate(Intent intent, String text, Scorecard game) {
        if (unsafe(text) || intent == Intent.REFUSE) throw new IllegalArgumentException(UNSUPPORTED);
        int count = 0;
        Player player = null;
        if (intent == Intent.RECENT_OVERS) {
            var recent = RECENT.matcher(text);
            if (!recent.find()) throw new IllegalArgumentException(UNSUPPORTED);
            String n = recent.group(1);
            count = n == null ? 1 : n.matches("[1-5]") ? Integer.parseInt(n)
                    : List.of("", "one","two","three","four","five").indexOf(n);
            text = recent.replaceFirst("overs");
        }
        if (intent == Intent.SIXES || intent == Intent.PLAYER_RUNS) {
            var roster = Stream.concat(game.first().players().stream(),game.second().players().stream()).toList();
            var tokens = Arrays.stream(text.split(" ")).filter(word -> !WORDS.contains(word)
                    || roster.stream().anyMatch(p -> Arrays.asList(normalize(p.name()).split(" ")).contains(word))).toList();
            String name = String.join(" ",tokens);
            var options = roster.stream()
                    .filter(p -> {
                        String full = normalize(p.name());
                        return full.equals(name) || Arrays.asList(full.split(" ")).contains(name);
                    }).toList();
            if (options.size() != 1) throw new IllegalArgumentException(PLAYER);
            player = options.getFirst();
        } else if (Arrays.stream(text.split(" ")).anyMatch(w -> !WORDS.contains(w))) {
            throw new IllegalArgumentException(UNSUPPORTED);
        }
        String anchor = switch (intent) {
            case TOP_SCORER -> "(top|highest|leading|most) (run )?(scorer|runs|score|scoring)";
            case MOST_WICKETS -> "(most|highest) wickets";
            case SIXES -> "sixes";
            case PLAYER_RUNS -> "runs|score|scored";
            case RECENT_OVERS -> "overs";
            case EXPENSIVE_OVER -> "expensive|costliest|most runs";
            case REQUIRED_RATE -> "required run rate|required rate|rrr|rate required";
            case RUNS_NEEDED -> "need|needed|needs";
            case PARTNERSHIP -> "stand|partnership";
            case BEST_ECONOMY -> "best economy";
            case BOUNDARIES -> "boundaries";
            case PREVIOUS_RESULT -> "(last|previous) (game|match)";
            case SCORE -> "score|scores";
            case WICKETS -> "wickets";
            case REFUSE -> throw new IllegalArgumentException(UNSUPPORTED);
        };
        if (intent == Intent.PREVIOUS_RESULT && !text.matches(".*\\b(result|won)\\b.*"))
            throw new IllegalArgumentException(UNSUPPORTED);
        if (!Pattern.compile("\\b(" + anchor + ")\\b").matcher(text).find()
                || (intent != Intent.PREVIOUS_RESULT && text.matches(".*\\b(last|previous) (match|game)\\b.*"))
                || (intent == Intent.WICKETS && text.contains("most"))
                || (intent == Intent.SCORE && text.matches(".*\\b(top|highest|most)\\b.*")))
            throw new IllegalArgumentException(UNSUPPORTED);
        return new Question(intent,count,player);
    }
}
