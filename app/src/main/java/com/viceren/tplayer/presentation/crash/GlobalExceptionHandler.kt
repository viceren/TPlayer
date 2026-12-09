package com.viceren.tplayer.presentation.crash

import android.content.Context
import android.content.Intent
import kotlin.system.exitProcess

/**
 * 全局未捕获异常处理器：把崩溃重定向到 [CrashActivity] 展示堆栈。
 *
 * #43 修复说明（此前被 lint `DefaultUncaughtExceptionDelegation` 标记）：
 * 1. **原实现用 `exitProcess(0)`** —— 退出码 0 = "正常退出"，系统与
 *    Google Play 崩溃上报都会把它当成干净退出，真实崩溃因此被吞掉。
 *    现改为非 0 退出码，让崩溃如实上报。
 * 2. **原实现完全替换了默认 handler**，一旦自身启动崩溃界面失败，
 *    进程会无声消失（用户看到"闪一下就没"）。现在捕获系统默认 handler
 *    （排除自身实例，防止二次安装时无限递归），在自身失败路径上委派给它。
 *
 * 为什么正常路径**不**委派：默认 handler（RuntimeInit 的
 * KillApplicationHandler）会立即杀进程，而崩溃界面尚未渲染完，
 * 用户就看不到堆栈了。故保持"先展示崩溃界面，再由我们终止进程"，
 * 仅在自身无法展示时才交还系统。
 */
class GlobalExceptionHandler(
  private val context: Context,
  private val activity: Class<*>,
) : Thread.UncaughtExceptionHandler {
  private val defaultHandler: Thread.UncaughtExceptionHandler? =
    Thread.getDefaultUncaughtExceptionHandler()?.takeIf { it !is GlobalExceptionHandler }

  override fun uncaughtException(
    t: Thread,
    e: Throwable,
  ) {
    val intent =
      Intent(context, activity)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        .putExtra("exception", e.stackTraceToString())

    val launched =
      runCatching { context.startActivity(intent) }
        .onFailure {
          // 崩溃界面起不来：绝不能无声消失，交还系统默认处理
          defaultHandler?.uncaughtException(t, e)
        }
        .isSuccess

    // 非 0 退出码：让系统/崩溃上报如实记为异常终止
    if (launched) exitProcess(2)
  }
}