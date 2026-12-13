package com.mediqueue.entity;

// Where an AI tool call came from. Must match the CHECK constraint in V3.
public enum ToolChannel {
    IN_APP,   // admin's "Ask analytics" box → POST /api/admin/agent/chat
    MCP       // an external MCP client (MCP Inspector, Claude Desktop) → /api/mcp
}