package org.fossify.phone.helpers

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager.IMPORTANCE_DEFAULT
import android.app.NotificationManager.IMPORTANCE_HIGH
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.telecom.Call
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import org.fossify.commons.extensions.notificationManager
import org.fossify.commons.extensions.setText
import org.fossify.commons.extensions.setVisibleIf
import org.fossify.phone.R
import org.fossify.phone.activities.CallActivity
import org.fossify.phone.receivers.CallActionReceiver

class CallNotificationManager(private val context: Context) {
    companion object {
        private const val CALL_NOTIFICATION_ID = 42
        private const val ACCEPT_CALL_CODE = 0
        private const val DECLINE_CALL_CODE = 1
        private const val ANSWER_ACTIVITY_CODE = 2
    }

    private val notificationManager = context.notificationManager
    private val callContactAvatarHelper = CallContactAvatarHelper(context)

    @SuppressLint("NewApi")
    fun setupNotification(lowPriority: Boolean = false) {
        getCallContact(context.applicationContext, CallManager.getPrimaryCall()) { callContact ->
            val callContactAvatar = callContactAvatarHelper.getCallContactAvatar(callContact)
            val callState = CallManager.getState()
            val isHighPriority = callState == Call.STATE_RINGING && !lowPriority
            val channelId =
                if (isHighPriority) "simple_dialer_call_high_priority" else "simple_dialer_call"
            createNotificationChannel(isHighPriority, channelId)

            val openAppIntent = CallActivity.getStartIntent(context)
            val openAppPendingIntent = PendingIntent.getActivity(
                context,
                0,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val acceptCallIntent = Intent(context, CallActionReceiver::class.java)
            acceptCallIntent.action = ACCEPT_CALL
            val acceptPendingIntent =
                PendingIntent.getBroadcast(
                    context,
                    ACCEPT_CALL_CODE,
                    acceptCallIntent,
                    PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_MUTABLE
                )

            val declineCallIntent = Intent(context, CallActionReceiver::class.java)
            declineCallIntent.action = DECLINE_CALL
            val declinePendingIntent =
                PendingIntent.getBroadcast(
                    context,
                    DECLINE_CALL_CODE,
                    declineCallIntent,
                    PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_MUTABLE
                )

            var callerName = callContact.name.ifEmpty { context.getString(R.string.unknown_caller) }
            if (callContact.numberLabel.isNotEmpty()) {
                callerName += " - ${callContact.numberLabel}"
            }

            val contentTextId = when (callState) {
                Call.STATE_RINGING -> R.string.is_calling
                Call.STATE_DIALING -> R.string.dialing
                Call.STATE_DISCONNECTED -> R.string.call_ended
                Call.STATE_DISCONNECTING -> R.string.call_ending
                else -> R.string.ongoing_call
            }

            val notification = buildNotification(
                channelId = channelId,
                callState = callState,
                isHighPriority = isHighPriority,
                callerName = callerName,
                callerAvatar = callContactAvatar,
                openAppPendingIntent = openAppPendingIntent,
                acceptPendingIntent = acceptPendingIntent,
                declinePendingIntent = declinePendingIntent,
                contentTextId = contentTextId,
            )
            // it's rare but possible for the call state to change by now
            if (CallManager.getState() == callState) {
                notificationManager.notify(CALL_NOTIFICATION_ID, notification)
            }
        }
    }

    private fun buildNotification(
        channelId: String,
        callState: Int?,
        isHighPriority: Boolean,
        callerName: String,
        callerAvatar: Bitmap?,
        openAppPendingIntent: PendingIntent,
        acceptPendingIntent: PendingIntent,
        declinePendingIntent: PendingIntent,
        contentTextId: Int,
    ): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isHighPriority) {
            return buildCallStyleIncomingNotification(
                channelId = channelId,
                callerName = callerName,
                callerAvatar = callerAvatar,
                openAppPendingIntent = openAppPendingIntent,
                declinePendingIntent = declinePendingIntent,
            )
        }

        val collapsedView = RemoteViews(context.packageName, R.layout.call_notification).apply {
            setText(R.id.notification_caller_name, callerName)
            setText(R.id.notification_call_status, context.getString(contentTextId))
            setVisibleIf(R.id.notification_accept_call, callState == Call.STATE_RINGING)

            setOnClickPendingIntent(R.id.notification_decline_call, declinePendingIntent)
            setOnClickPendingIntent(R.id.notification_accept_call, acceptPendingIntent)

            if (callerAvatar != null) {
                setImageViewBitmap(
                    R.id.notification_thumbnail,
                    callContactAvatarHelper.getCircularBitmap(callerAvatar)
                )
            }
        }

        val builder = Notification.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_phone_vector)
            .setContentIntent(openAppPendingIntent)
            .setCategory(Notification.CATEGORY_CALL)
            .setCustomContentView(collapsedView)
            .setOngoing(true)
            .setUsesChronometer(callState == Call.STATE_ACTIVE)
            .setChannelId(channelId)
            .setStyle(Notification.DecoratedCustomViewStyle())

        if (isHighPriority) {
            builder.setFullScreenIntent(openAppPendingIntent, true)
        }

        return builder.build()
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun buildCallStyleIncomingNotification(
        channelId: String,
        callerName: String,
        callerAvatar: Bitmap?,
        openAppPendingIntent: PendingIntent,
        declinePendingIntent: PendingIntent,
    ): Notification {
        val personBuilder = Person.Builder()
            .setName(callerName)
            .setImportant(true)
        if (callerAvatar != null) {
            val circularBitmap = callContactAvatarHelper.getCircularBitmap(callerAvatar)
            personBuilder.setIcon(Icon.createWithBitmap(circularBitmap))
        }
        val caller = personBuilder.build()

        // Use a direct Activity PendingIntent for Answer to comply with Android 12+ trampoline restrictions.
        val answerActivityPendingIntent = PendingIntent.getActivity(
            context,
            ANSWER_ACTIVITY_CODE,
            CallActivity.getAcceptIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return Notification.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_phone_vector)
            .setContentIntent(openAppPendingIntent)
            .setCategory(Notification.CATEGORY_CALL)
            .setOngoing(true)
            .setChannelId(channelId)
            .addPerson(caller)
            .setStyle(Notification.CallStyle.forIncomingCall(caller, declinePendingIntent, answerActivityPendingIntent))
            .setFullScreenIntent(openAppPendingIntent, true)
            .build()
    }

    fun createNotificationChannel(isHighPriority: Boolean, channelId: String) {
        val name = if (isHighPriority) {
            context.getString(R.string.call_notification_channel_high_priority)
        } else {
            context.getString(R.string.call_notification_channel)
        }

        val importance = if (isHighPriority) IMPORTANCE_HIGH else IMPORTANCE_DEFAULT
        NotificationChannel(channelId, name, importance).apply {
            setSound(null, null)
            notificationManager.createNotificationChannel(this)
        }
    }

    fun cancelNotification() {
        notificationManager.cancel(CALL_NOTIFICATION_ID)
    }
}
