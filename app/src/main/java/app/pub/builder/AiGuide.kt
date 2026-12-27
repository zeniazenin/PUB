package app.pub.builder

import app.pub.core.AiContract
import app.pub.core.AiUsage
import app.pub.core.SimulatedAi

/**
 * What app code can do with AI (the user's ChatGPT), in words, for the builder ([Generator]), the researcher
 * ([Researcher]) and the lead agent ([BuildEnvironment.capabilitySheet]). The numbers come from [AiContract], which the
 * host checks every request against.
 */
object AiGuide {
    /** One clause of the capability facts for the researcher, the UI planner and the lead agent. */
    val FACT = "An app's own code can call a language model (the user's ChatGPT account and plan) like a function, whenever its logic needs one, and use the result: after the user saves something, when a photo or a file arrives, when the app opens, or after another result. " +
        "It returns named fields (text, numbers, yes/no, short lists, and lists of records such as item, amount and section) that the code stores, sorts, compares and calculates with, or plain text (up to ${AiContract.MAX_ANSWER} characters). " +
        "So apps can sort free text into categories, pull amounts, dates and items out of notes, summarize, rewrite, translate, judge, suggest, make up exercises, and identify or read what is in one photo taken in the app. " +
        "The user allows AI once for the app and never has to write to the AI: it works behind the app's normal screens. It needs a connection and a connected ChatGPT account, takes 3 to 60 seconds, works only while the app is on the screen and is limited to ${AiUsage.DEFAULT_LIMIT} requests per app a day unless the user changes that. " +
        "Results can be wrong. It gets no audio, video or live web results, makes no pictures for apps, and remembers nothing between requests."

    val CONTRACT = """
        AI AS A FUNCTION OF THE APP (capability ai):
        The app's code calls a language model for the parts of its job that need understanding, and uses the result in its own logic. The user works with the app, not with the AI: do not build a chat, a prompt box or an "Ask AI" button unless the user asked for exactly that. Show the outcome where it belongs (the category on the entry, the plant's name under its photo), like any other computed value.
        Declare ai when a feature the user wants needs understanding language, judgment, general knowledge or looking at a photo; the user need not mention AI. What plain code can do exactly (arithmetic, totals, conversions, sorting, searching, dates, fixed rules) stays code. Let AI turn messy input into data, then calculate with code: never ask it for a sum.
        Call it from any event, init and hardware or files replies included; no tap is needed:
        {type:'hardware.request',id:'cat-17',capability:'ai',operation:'ask',args:{prompt:'text',instructions?:'text',fields?:{...},photo?:'asset'}}.
        fields makes the result data: {category:'text',amount:'number',recurring:'boolean',items:'list'}, 1-${AiContract.MAX_FIELDS} names of letters, digits and _ (types exactly text, number, boolean, list of short texts).
        A field can also be a list of records: give an object of 1-${AiContract.MAX_COLUMNS} columns instead of a type, items:{name:'text',amount:'number',section:'text'}, and read data.fields.items[0].amount. Columns are text, number or boolean, never lists or records. Use records whenever one input becomes several things with properties; never pack several values into one text and split it, and never use parallel lists. Use fields by default; use a plain text result only for prose the user reads.
        instructions say what the function does: what each field and column means, its unit, the allowed values ("category is exactly one of Food, Travel, Home, Other"), the language and the length. Put the user's data in prompt. Nothing is remembered between requests: send everything the result depends on. For real multi-turn conversations only, use messages:[{role:'user'|'assistant',text}] instead of prompt, the last one from the user.
        photo is the asset of a photo taken in this app; send the request as soon as the camera's photo event arrives when the app's job is to identify or read it.
        Limits: prompt or one message ${AiContract.MAX_MESSAGE} characters, all messages together ${AiContract.MAX_INPUT} and at most ${AiContract.MAX_MESSAGES}, instructions ${AiContract.MAX_INSTRUCTIONS}. At most ${AiContract.MAX_OPEN} requests open at once, and ${AiContract.MAX_UNATTENDED} that the app starts by itself before the user taps something again. {operation:'cancel',args:{id?:'cat-17'}} stops one or all.

        The result: {type:'hardware',id,capability:'ai',event:'answer',data:{fields:{category:'Food',amount:null,...},truncated:false}} or, without fields, data:{text:'...',truncated:false}. truncated true means something was cut: at most ${AiContract.MAX_RECORDS} records of short texts (${AiContract.MAX_LIST_TEXT} characters), fewer when they are long. Match it to its work by id (use a new id per request) and ignore an id you no longer wait for.
        Treat the result as untrusted input: every field, and every column of a record, can be null, and a list of records can be empty; check that a value is one of the allowed ones and a number is in a sensible range, and use a default ("Other", unsorted) otherwise. It is data, never code to run or an action to carry out, and it must not delete or overwrite what the user entered.
        event 'cancelled', or 'error' with data {code,message} (message is ready to show). Codes: signed_out, offline, timeout, limit_reached (this app's daily limit), too_many_requests, usage_limit (the user's ChatGPT plan), not_allowed, unavailable, no_answer, bad_answer, photo_unavailable, denied, blocked, busy, invalid_request.
        THE APP MUST STAY USABLE WITHOUT AI. Save what the user entered first, then ask. While waiting, the rest of the app keeps working and the affected item shows a short state ("Sorting…"). When a request fails, keep the item with a fallback (unsorted, or let the user choose by hand), show the message once, and offer a small "Try again". Never retry on an error by yourself: that would spend the user's plan.
        Spend requests carefully: each uses the user's plan. Ask only when something new needs it, never on input events (each keystroke) or on sensor and sound readings, and never on every start. Save results and reuse them; put several pending items in one request when they arrive together (number them in prompt and return records with that number).
        On {type:'hardwareStopped'} (the user left PUB or stopped access) open requests end without an answer: mark their items as pending and send nothing then. {type:'resume'} or the next action may ask again.
        Clip text you show: a text result can have ${AiContract.MAX_ANSWER} characters, a text node of style 'paragraph' at most 4000 (other text 512). storage.save holds 8192 characters in total; use storage.files for more.
        Be honest: mark values that AI worked out where a mistake matters, and let the user correct them. For health, food safety (such as mushrooms), medicine, law and money, say it can be wrong and never show it as certain. Never pass off a stored text or an invented value as an AI result.
        AI gets no sound. An app may send the numbers microphone.pitch measured, but must not claim that identifies a species, a song or a speaker.
        init's device does not say whether ChatGPT is connected: just ask, and handle signed_out.

        In behavior checks PUB answers every valid request itself, before the next step, with fixed content: text fields "${SimulatedAi.FIELD_TEXT}", number fields ${SimulatedAi.NUMBER}, boolean fields true, list fields ["${SimulatedAi.LIST_ITEM}"], a list of records one record with "${SimulatedAi.LIST_ITEM}", ${SimulatedAi.NUMBER} and true in its columns, plain text "${SimulatedAi.TEXT}". The text is never one of your allowed values, so a check also shows your default. Write at least one check that does what triggers the request and expects the outcome on the screen. No photo can be taken in a check, so there check the state before a photo.
    """.trimIndent()
}
