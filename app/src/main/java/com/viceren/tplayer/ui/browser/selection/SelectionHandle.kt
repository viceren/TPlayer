package com.viceren.tplayer.ui.browser.selection

/**
 * 选择状态的共享句柄（#33 完整）。
 *
 * MainScreen 的静态共享字段只持有本接口而非 SelectionManager 实现类：
 * 实现类内部含 Activity Context，被进程级 object 长期持有会让整个 Activity
 * 无法 GC。接口只暴露状态查询与纯状态操作，不持有任何 Context。
 */
interface SelectionHandle {
  /** 当前是否处于选择模式 */
  val isInSelectionMode: Boolean

  /** 已选数量 */
  val selectedCount: Int

  /** 清空选择（纯状态操作，可安全地从任何线程调用） */
  fun clear()
}