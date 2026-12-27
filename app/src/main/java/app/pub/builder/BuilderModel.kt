package app.pub.builder

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import app.pub.auth.ModelChoice
import app.pub.core.ProjectBundle
import app.pub.projects.SavedProject

/** Activity ViewModels observe a process-owned controller; clearing an Activity never cancels a build. */
interface BuilderState {
    val backgroundManaged:Boolean
    val buildInProgress:Boolean
    val hasBuildResult:Boolean
    val historySessionId:String
    val capturePending:VisualCaptureRequest?
    val visualReview:String?
    val visualReviewError:String?
    val editingProject:SavedProject?
    /**
     * The edited app's stored spec (its original request, saved research and behavior checks), read in the
     * background; null while loading, for a new app and for an app without one (apps saved before specs existed,
     * until their first saved edit).
     */
    val editingSpec:app.pub.core.AppSpec?
    /** Short notice when the edited app's spec exists but could not be read; edits then research the change only. */
    val editingSpecNote:String?
    val imageToolsUnavailable:Boolean
    val account:String?
    val models:List<ModelChoice>
    val selectedModel:String
    val automaticModelSelection:Boolean
    val modelSelectionNote:String
    var prompt:String
    val busy:String?
    val message:String?
    val draft:ProjectBundle?
    val draftHistoryId:String?
    /**
     * The user's requests that produced [draft], oldest first: the build it started from (a new app's idea, or the first
     * change to a saved app), then each change made to the draft. Automatic repairs are not included; empty without a draft.
     */
    val draftRequests:List<String>
    /**
     * What the user and PUB said about this app, oldest first: the user's messages and PUB's replies (answers, questions,
     * what a build did and could not do). It is the builder's memory, kept with the draft and with a saved app.
     */
    val conversation:app.pub.core.Conversation
    /** The latest turn ended in a reply instead of a new draft: an answer, a question, or a build that changed nothing. */
    val lastTurnReplied:Boolean
    /** The message of the turn that is running (typed, built anyway, or the answers of a form); null when none is. */
    val sending:String?
    /** Research for the build in progress or the current draft; null when research was skipped or failed. */
    val researchBrief:app.pub.core.ResearchBrief?
    /** Short notice when research fell back to model knowledge or could not complete. */
    val researchNote:String?
    /** The build's UI plan (from the planning step), shown beside its research. */
    val uiPlan:app.pub.core.UiPlan?
    /** Why the latest build has no UI plan, when planning failed. */
    val uiPlanNote:String?
    /**
     * The build's behavior checks, fixed by its initial generation. null when none were requested (fake
     * backends, older drafts); empty when they were requested but the model supplied none that were usable.
     */
    val draftTests:app.pub.core.AppTestSuite?
    /** Latest behavior-check results for the current draft; null until checks have run on it. */
    val checksReport:app.pub.core.ChecksReport?
    /** Why checks still fail, could not run or could not be repaired. Never blocks preview or save. */
    val checksError:String?
    /** What the lead agent looked at or did in the latest turn, one line each, and any change of model. Not persisted. */
    val agentActivity:List<String>
    /** What the lead agent remembers about the user across apps. */
    val agentMemory:app.pub.core.AgentMemory
    /** Why the memory could not be read or changed. */
    val agentMemoryError:String?
    val agentMemoryEnabled:Boolean
    /** The user's own model per job, by [app.pub.core.ModelRouting.Role] ID; a job without one is PUB's choice. */
    val roleModels:Map<String,String>
    fun selectRoleModel(role:app.pub.core.ModelRouting.Role,id:String?)
    fun forgetNote(id:String)
    fun clearAgentMemory()
    fun enableAgentMemory(enabled:Boolean)
    val history:List<PromptHistoryEntry>
    val historyError:String?
    /** A newly designed icon for a saved app, waiting for the user to use or dismiss it. */
    val iconProposal:IconProposal?
    /** Why the last icon redesign did not produce a proposal. */
    val iconDesignError:String?
    fun redesignIcon(project:SavedProject)
    fun clearIconProposal()
    fun projectUpdated(project:SavedProject)
    fun beginEdit(project:SavedProject)
    fun beginCreate()
    fun refreshHistory()
    fun markSaved(historyId:String?,projectId:String,name:String)
    fun setVisible(value:Boolean)
    fun connect()
    fun selectModel(id:String)
    fun useAutomaticModel()
    fun refreshModels()
    fun disconnect()
    /** Sends the message in [prompt] to the lead agent, which answers it, asks about it or builds. */
    fun generate(context:String)
    /** Builds the user's latest message although PUB answered it or asked about it instead. */
    fun buildAnyway(context:String)
    /**
     * Sends what the user entered in the form of PUB's latest question ([app.pub.core.AskSurface]) as their next message:
     * the answers in words, followed by anything typed in [prompt].
     */
    fun answerForm(context:String,answer:app.pub.core.AskSurface.Answer)
    fun clearDraft()
    fun captureFailed(reason:String)
    fun captureFailed(token:String,reason:String)
    fun reviewCapture(token:String,png:ByteArray)
    fun retryVisualReview(context:String)
    fun cancel()
}

object BuilderControllers {
    private var instance:BuilderController?=null
    @Synchronized fun get(application:Application):BuilderController = instance ?: BuilderController(application).also {instance=it}
    @Synchronized internal fun replaceForTest(value:BuilderController?):BuilderController? {val old=instance;instance=value;return old}
}
class BuilderModel private constructor(application:Application, private val controller:BuilderController, private val owned:Boolean):
    AndroidViewModel(application),BuilderState by controller {
    @JvmOverloads constructor(application:Application,backend:BuilderBackend?=null,historyContext:Context=application):this(
        application,if(backend==null) BuilderControllers.get(application) else BuilderController(application,backend,historyContext),backend!=null)
    companion object {const val MAX_VISUAL_REPAIRS=2}
    override fun onCleared() {if(owned) controller.close();super.onCleared()}
}
