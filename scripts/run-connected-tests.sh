#!/usr/bin/env bash
# Runs the instrumented suite the release gate cares about.
#
# The emulator runner occasionally loses adb right after the last test, which fails the
# Gradle task even though every test passed. One recovery attempt is cheap; whether the
# run is acceptable is decided from the test XML afterwards, not from this exit code.
set -uo pipefail

CLASSES=com.materialchat.util.AttachmentImporterTest,com.materialchat.util.GeneratedImageActionsTest,com.materialchat.data.repository.ConversationAttachmentCleanupTest,com.materialchat.ui.screens.chat.ChatViewModelAttachmentCleanupTest,com.materialchat.assistant.service.MaterialChatVoiceInteractionSessionTest,com.materialchat.assistant.voice.RecognitionContractTest,com.materialchat.assistant.ui.AssistantNeuralParticleFieldTest,com.materialchat.assistant.voice.SherpaNeuralSpeechTest,com.materialchat.assistant.attach.AssistantAttachmentDeliveryTest,com.materialchat.util.CameraCaptureTest,com.materialchat.ui.screens.chat.components.MessageBubbleTapThroughScrollTest,com.materialchat.ui.screens.chat.MessageListMemoryChipTest,com.materialchat.ui.screens.chat.components.MessageBubbleTapRoutingTest,com.materialchat.ui.screens.chat.MessageListDisclosureTouchTest,com.materialchat.assistant.service.AssistantScreenContextCaptureTest,com.materialchat.data.repository.ConnectionCheckArchiveTest,com.materialchat.data.repository.ChatDigestQueryTest,com.materialchat.ui.screens.memories.AboutYouCardTest,com.materialchat.ui.navigation.NewChatWithoutMemoryTest,com.materialchat.ui.screens.chat.components.ChatStreamingSurfaceTest,com.materialchat.ui.screens.chat.MessageListTallReplyTest,com.materialchat.ui.screens.chat.PlainRepliesTest,com.materialchat.ui.screens.chat.ChatOpenAndFinishTest,com.materialchat.ui.screens.chat.ChatVsFlowTest,com.materialchat.ui.whatsnew.WhatsNewSheetTest,com.materialchat.ui.screens.conversations.ConversationPinTest,com.materialchat.ui.screens.conversations.HomeListRegressionTest,com.materialchat.data.repository.HomeDataRegressionTest,com.materialchat.assistant.actions.ClockHandoffTest,com.materialchat.data.repository.InterruptedStreamCleanupTest,com.materialchat.ui.screens.chat.components.ChatWorkingIndicatorTest,com.materialchat.ui.screens.chat.components.MessageBubbleThinkingTest,com.materialchat.notifications.ResponseNotificationTest,com.materialchat.ui.glass.GlassControlsTest,com.materialchat.ui.screens.insights.InsightsGraphsTest

# A hosted phone is slow enough for its own launcher to stop answering now and then. The box that says so
# covers the app under test; a change of configuration makes the system read the setting.
adb shell settings put global hide_error_dialogs 1 || true
adb shell cmd uimode night yes || true
adb shell cmd uimode night no || true

run_connected() {
  ./gradlew :app:connectedGithubDebugAndroidTest --no-daemon --max-workers=2 \
    -Pkotlin.compiler.execution.strategy=in-process \
    -Dorg.gradle.jvmargs=-Xmx2g \
    -Pandroid.testInstrumentationRunnerArguments.class="$CLASSES"
}

if run_connected; then
  exit 0
fi

echo 'connected run failed; restarting adb and retrying once'
adb kill-server || true
sleep 5
adb start-server || true
sleep 5
run_connected
