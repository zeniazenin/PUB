package app.pub.core;

/**
 * What PUB's lead agent is told about the form it may send with a question ({@link AskSurface}): the message, PUB's
 * catalog and one example. It lives beside the validator, and {@code AskSurfaceTest} checks that the example is a valid
 * form and that the text names every component and function the validator accepts, so the two cannot drift apart
 * unnoticed.
 */
public final class AskGuide {
    private AskGuide() {}

    /** A form the validator accepts, as the agent would write it. */
    public static final String EXAMPLE = "{\"version\":\"1.0\",\"createSurface\":{\"surfaceId\":\"ask\",\"catalogId\":\"" + AskSurface.CATALOG_ID + "\","
            + "\"dataModel\":{\"kind\":[\"journal\"],\"birds\":\"\"},\"components\":["
            + "{\"id\":\"root\",\"component\":\"Column\",\"children\":[\"kind\",\"birds\",\"go\"]},"
            + "{\"id\":\"kind\",\"component\":\"ChoicePicker\",\"label\":\"What should it do?\",\"variant\":\"mutuallyExclusive\",\"displayStyle\":\"chips\","
            + "\"options\":[{\"label\":\"Keep a journal\",\"value\":\"journal\"},{\"label\":\"Play recorded calls\",\"value\":\"play\"}],\"value\":{\"@path\":\"/kind\"}},"
            + "{\"id\":\"birds\",\"component\":\"TextField\",\"label\":\"Birds to list first\",\"placeholder\":\"Robin, blackbird\",\"value\":{\"@path\":\"/birds\"}},"
            + "{\"id\":\"go\",\"component\":\"Button\",\"variant\":\"primary\",\"child\":\"goText\","
            + "\"action\":{\"event\":{\"name\":\"answer\",\"context\":{\"kind\":{\"@path\":\"/kind\"},\"birds\":{\"@path\":\"/birds\"}}}},"
            + "\"@checks\":[{\"condition\":{\"@call\":\"required\",\"args\":{\"value\":{\"@path\":\"/kind\"}}},\"message\":\"Choose one\"}]},"
            + "{\"id\":\"goText\",\"component\":\"Text\",\"text\":\"Build it\"}]}}";

    /** The section of the lead agent's instructions about forms. */
    public static final String TEXT = String.join("\n",
            "A FORM WITH YOUR QUESTION (only with action \"ask\")",
            "With \"ask\" you may add \"form\": one A2UI v1.0 createSurface message. PUB draws it under your question as a native form on the phone, so the user taps an answer instead of typing one. Send a form whenever the answer is a choice between options, a yes or no, a number, a date or a short text. With a form you may ask up to four closely related things at once, each as its own input; without one, ask ONE question.",
            "reply must still be the whole question in words, with the options: it is shown above the form, it is all that is shown when the form cannot be drawn, and it is what later turns remember. A form outside the rules below is dropped without a word.",
            "The user's answer comes back as their next message, one \"label: value\" line per input, so give every input a label that makes sense on such a line.",
            "Shape: {\"version\":\"1.0\",\"createSurface\":{\"surfaceId\":\"ask\",\"catalogId\":\"" + AskSurface.CATALOG_ID + "\",\"dataModel\":{…},\"components\":[…]}}",
            "- components is a flat list. Each has a unique \"id\" and a \"component\" type. The one with id \"root\" is a Column whose children are the ids of the others, top to bottom. The form is one vertical list.",
            "- dataModel holds the starting values. Every input's \"value\" is a binding {\"@path\":\"/key\"} to its place in dataModel. Preselect the most likely answer there.",
            "The catalog is all there is: no Row, List, Card, Tabs, Modal, Divider, Image, Icon, Video, AudioPlayer, links, Markdown, templates or other functions. Labels and texts are written out, never bound or computed.",
            "- Column {children:[ids]}",
            "- Text {text (max " + AskSurface.MAX_TEXT + "), variant?:\"body\"|\"caption\"}: a line of explanation.",
            "- TextField {label, value, placeholder?, variant?:\"shortText\"|\"longText\"|\"number\"}: the value is a string of at most " + AskSurface.MAX_VALUE + " characters. A longText field holds up to " + AskSurface.MAX_LONG_VALUE + ": use it when the user should paste or list something. All the text typed into one form shares about " + AskSurface.MAX_LONG_VALUE + " characters, so ask for one long text at a time.",
            "- CheckBox {label, value}: true or false.",
            "- ChoicePicker {label, options:[{label,value}] (1-" + AskSurface.MAX_OPTIONS + "), value, variant?:\"mutuallyExclusive\"|\"multipleSelection\", displayStyle?:\"chips\"|\"checkbox\"}: the value is ALWAYS an array of option values, also when one may be chosen.",
            "- Slider {label, value, min? (0), max, steps?}: a number.",
            "- DateTimeInput {label, value, enableDate?, enableTime?, min?, max?}: the value is \"\" or \"2026-12-05\", \"14:30\" or \"2026-12-05T14:30\".",
            "- Button {child (the id of a Text that is its label), variant?:\"primary\"|\"default\"|\"borderless\", action:{event:{name, context?:{key: a value or {\"@path\":…}}}}}: a tap sends the answers. One to " + AskSurface.MAX_BUTTONS + " buttons; several only when each means a different answer.",
            "Checks: an input or a Button may have \"@checks\":[{\"condition\":{\"@call\":\"required\"|\"length\"|\"numeric\"|\"email\",\"args\":{\"value\":{\"@path\":…},\"min\"?,\"max\"?}},\"message\":\"…\"}] (length and numeric need min or max). An input shows the message while its check fails; a Button with a failing check cannot be tapped, so what must be filled in before sending is checked on the Button.",
            "Limits: " + AskSurface.MAX_INPUTS + " inputs, and " + AskSurface.MAX_ITEMS + " texts, inputs and buttons in all. Never ask for passwords, payment details or other secrets.",
            "Example: " + EXAMPLE);
}
