/**
 * pi's extensions for the Assistant's agent (ADR 0079). The extensions run in a Node process of their own
 * ({@link com.termux.app.assistant.extensions.ExtensionHost}); the loop, the models, the approvals and the
 * storage stay here. None runs until the user enabled it.
 */
package com.termux.app.assistant.extensions;
