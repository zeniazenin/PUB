package app.pub.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * What PUB says back to the user after a turn that ran a build, and what the reviewers and automatic repairs are told
 * the user asked for. Plain text built from the lead agent's decision ({@link AgentDecision}), the builder's report
 * ({@link BuildReport}) and the conversation ({@link Conversation}); nothing here calls a model.
 */
public final class BuildReplies {
    public static final String UNCHANGED = "I didn't change the app.";
    public static final String UNCHANGED_UNEXPLAINED = "The builder returned the app exactly as it was and did not say why. "
        + "Say what should be different in other words, or ask me what is possible.";
    public static final String LABEL_ONLY = "Only the app's name or description changed. Its screens and what it does are the same as before.";
    /** The most the reviewers and repairs read of what the user asked for. */
    public static final int MAX_INSTRUCTION_CHARS = 12_000;

    private BuildReplies() {}

    /**
     * PUB's reply after a build that produced a new draft: the builder's own report, or else what the lead agent said it
     * would do, or else a plain line. Limits the lead agent found are added when the report names none, so the user
     * always hears them. {@code labelOnly} says the package differs from the app before only in its name or description.
     */
    public static String built(AgentDecision decision, BuildReport report, String name, boolean change, boolean labelOnly) {
        String text = report == null ? "" : report.toText();
        String body = !text.isBlank() ? text : !decision.reply.isBlank() ? decision.reply : (change ? "Updated " : "Built ") + name + ".";
        StringBuilder out = new StringBuilder(body);
        String limits = decision.limitsText();
        if (!limits.isEmpty() && (report == null || report.notDone.isEmpty())) out.append("\n\n").append(limits);
        if (labelOnly) out.append("\n\n").append(LABEL_ONLY);
        return out.toString();
    }

    /** PUB's reply when a change came back as the same app: that nothing changed, and why as far as anyone said. */
    public static String unchanged(AgentDecision decision, BuildReport report) {
        StringBuilder why = new StringBuilder();
        if (report != null) {
            for (BuildReport.Gap gap : report.notDone) {
                if (why.length() > 0) why.append('\n');
                why.append("• ").append(gap.what);
                if (!gap.why.isEmpty()) why.append(": ").append(gap.why);
            }
        }
        if (why.length() == 0) why.append(decision.limitsText());
        if (why.length() == 0) why.append(UNCHANGED_UNEXPLAINED);
        return UNCHANGED + "\n\n" + why;
    }

    /**
     * Everything the user asked for, oldest first, for the visual review and automatic repairs, so that neither undoes
     * an instruction: the request the app was first built from ({@code origin}, may be null), the user's messages in the
     * conversation and the {@code latest} request, without repeats. One request is returned as it is; several are
     * numbered with the latest marked, and past {@code max} characters the first and the latest are the ones kept.
     */
    public static String userInstructions(String origin, Conversation conversation, String latest, int max) {
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        if (origin != null && !origin.isBlank()) unique.add(origin.strip());
        for (String message : conversation.userMessages()) if (!message.isBlank()) unique.add(message.strip());
        if (latest != null && !latest.isBlank()) {
            // The latest request always ends the list, even when it repeats an earlier one.
            unique.remove(latest.strip());
            unique.add(latest.strip());
        }
        List<String> all = new ArrayList<>(unique);
        if (all.isEmpty()) return "";
        if (all.size() == 1) return ChecksReport.clip(all.get(0), max);
        int each = Math.max(200, max / 4);
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            lines.add((i + 1) + ". " + (i == all.size() - 1 ? "(latest) " : "") + ChecksReport.clip(all.get(i), each));
        }
        int dropped = 0;
        while (lines.size() > 2 && length(lines) > max - 48) { lines.remove(1); dropped++; }
        if (dropped > 0) lines.add(1, "[" + dropped + " earlier " + (dropped == 1 ? "instruction" : "instructions") + " left out]");
        return ChecksReport.clip(String.join("\n", lines), max);
    }

    public static String userInstructions(String origin, Conversation conversation, String latest) {
        return userInstructions(origin, conversation, latest, MAX_INSTRUCTION_CHARS);
    }

    /**
     * The request a new app counts as first built from: what the user said before the build (answers to PUB's questions
     * included), then the request itself, within {@link AppSpec#MAX_REQUEST}.
     */
    public static String firstRequest(Conversation conversation, String request) {
        LinkedHashSet<String> unique = new LinkedHashSet<>(conversation.userMessages());
        unique.remove(request);
        unique.add(request);
        String joined = String.join("\n\n", unique);
        if (joined.length() <= AppSpec.MAX_REQUEST) return joined;
        // Too long: the request that was built is kept whole, with as much of what led to it as fits.
        int room = AppSpec.MAX_REQUEST - request.length() - 2;
        if (room < 40) return ChecksReport.clip(request, AppSpec.MAX_REQUEST);
        unique.remove(request);
        return ChecksReport.clip(String.join("\n\n", unique), room) + "\n\n" + request;
    }

    private static int length(List<String> lines) {
        int total = 0;
        for (String line : lines) total += line.length() + 1;
        return total;
    }
}
