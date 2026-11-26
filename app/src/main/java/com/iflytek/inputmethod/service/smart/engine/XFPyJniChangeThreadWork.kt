package com.iflytek.inputmethod.service.smart.engine

/**
 * 占位回调接口。so 的 registerNatives 会在签名里引用它，必须存在同名类型。
 * 真正的回调行为不在 CyIME 侧实现（阶段 0 只求加载成功）。
 */
internal interface XFPyJniChangeThreadWork
