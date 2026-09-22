// 记录从首页「发送」跳转到会话页的首条消息。
// 用模块级变量（而非 history.state）：读取后即清除，页面刷新时模块重建，
// 因此刷新会话页不会把首条消息再发一遍。
export const pendingInitialMessage = { value: null }
