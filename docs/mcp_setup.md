C:\Users\dsodo\.claude.json


,
        "ds-dev-mcp": {
          "command": "java",
          "args": [
	    "--enable-native-access=ALL-UNNAMED",
            "--class-path",
            "C:\\Users\\dsodo\\project\\2026\\dscw\\lib\\*",
            "C:\\Users\\dsodo\\project\\2026\\dscw\\src\\main\\java\\com\\sodol\\dscw\\mcp\\dev_mcp\\DevMcp.java",
            "--stdio",
            "--wd",
            "C:\\Users\\dsodo\\project\\2026\\dscw",
            "C:\\Users\\dsodo\\project\\2026\\dscw",
            "C:\\Users\\dsodo\\project\\2026\\test_git_dir"
          ]
        }



======================================= old -=======================================

"projects": {
"C:/Users/dsodo/project/2026/ds_claude_workstation": {
"allowedTools": [],
"mcpContextUris": [],

"mcpServers": {

        "ds-build": {
          "command": "java",
          "args": [
            "--class-path",
            "C:\\Users\\dsodo\\project\\2026\\ds_claude_workstation\\lib\\*",
            "C:\\Users\\dsodo\\project\\2026\\ds_claude_workstation\\src\\main\\java\\com\\sodol\\utils\\BuildMcpServer.java",
            "--mcp"
          ]
        }

},


      "mcpServers": {
        "sputnik-mcp": {
          "type": "http",
          "url": "http://localhost:43876/mcp",
          "headers": {
            "Authorization": "Bearer dscw"
          }
        }
      },



        "ds-dev-mcp": {
          "command": "java",
          "args": [
            "--class-path",
            "C:\\Users\\dsodo\\project\\2026\\dscw\\lib\\*",
            "C:\\Users\\dsodo\\project\\2026\\dscw\\src\\main\\java\\com\\sodol\\dscw\\mcp\\dev_mcp\\DevMcp.java",
            "--stdio",
            "--wd",
            "C:\\Users\\dsodo\\project\\2026\\dscw",
            "C:\\Users\\dsodo\\project\\2026\\dscw",
            "C:\\Users\\dsodo\\project\\2026\\test_git_dir"
          ]
        }




