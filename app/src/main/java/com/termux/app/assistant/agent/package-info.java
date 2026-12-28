/**
 * The Assistant as an agent (ADR 0077): a loop, a list of tools and the chat they are kept in. For a
 * model that takes tools and has room for them; a small one is answered by the guided engine in the
 * package above. Nothing here touches a view, and the loop knows no tool by name.
 */
package com.termux.app.assistant.agent;
