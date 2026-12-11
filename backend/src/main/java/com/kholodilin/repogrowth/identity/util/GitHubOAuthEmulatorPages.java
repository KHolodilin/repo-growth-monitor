package com.kholodilin.repogrowth.identity.util;

/** HTML pages for the mock GitHub OAuth emulator. */
public final class GitHubOAuthEmulatorPages {

  private GitHubOAuthEmulatorPages() {}

  public static String loginFormPage(
      String clientId,
      String redirectUri,
      String state,
      String responseType,
      String codeChallenge,
      String codeChallengeMethod,
      String loginValue,
      String errorMessage) {
    StringBuilder html = new StringBuilder();
    html.append("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\">");
    html.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">");
    html.append("<title>Sign in to GitHub · Mock</title>");
    html.append("<style>");
    html.append(
        "body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;");
    html.append(
        "background:#f6f8fa;color:#1f2328;font-family:-apple-system,BlinkMacSystemFont,\"Segoe"
            + " UI\",Helvetica,Arial,sans-serif;}");
    html.append(
        ".card{width:100%;max-width:20.5rem;padding:1.5rem;border:1px solid"
            + " #d0d7de;border-radius:6px;background:#ffffff;box-shadow:0 1px 3px"
            + " rgba(31,35,40,.04);}");
    html.append(".mark{display:flex;justify-content:center;margin-bottom:1rem;color:#1f2328;}");
    html.append("h1{margin:0 0 1rem;font-size:1.25rem;font-weight:300;text-align:center;}");
    html.append(
        "label{display:block;font-size:0.875rem;font-weight:600;margin:0.75rem 0 0.35rem;}");
    html.append(
        "input[type=text],input[type=password]{width:100%;box-sizing:border-box;padding:0.4rem"
            + " 0.75rem;border:1px solid #d0d7de;border-radius:6px;background:#ffffff;color:#1f2328;}");
    html.append("input:focus{outline:2px solid #0969da;outline-offset:-1px;border-color:#0969da;}");
    html.append(
        "button[type=submit]{width:100%;margin-top:1rem;padding:0.55rem"
            + " 1rem;border:0;border-radius:6px;background:#1f883d;color:#fff;font-weight:600;cursor:pointer;}");
    html.append("button[type=submit]:hover{background:#1a7f37;}");
    html.append(
        ".error{margin:0 0 0.75rem;padding:0.6rem 0.75rem;border:1px solid"
            + " #ff8182;border-radius:6px;background:#ffebe9;color:#cf222e;font-size:0.875rem;}");
    html.append(
        ".cancel{display:block;margin-top:1rem;text-align:center;color:#0969da;font-size:0.875rem;text-decoration:none;}");
    html.append(".hint{margin:1rem 0 0;color:#656d76;font-size:0.75rem;text-align:center;}");
    html.append("</style></head><body><main class=\"card\">");
    html.append("<div class=\"mark\" aria-hidden=\"true\">");
    html.append(
        "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"48\" height=\"48\" viewBox=\"0 0 16"
            + " 16\" fill=\"currentColor\">");
    html.append(
        "<path d=\"M8 0C3.58 0 0 3.58 0 8c0 3.54 2.29 6.53 5.47 7.59.4.07.55-.17.55-.38"
            + " 0-.19-.01-.82-.01-1.49-2.01.37-2.53-.49-2.69-.94-.09-.23-.48-.94-.82-1.13-.28-.15-.68-.52-.01-.53.63-.01"
            + " 1.08.58 1.23.82.72 1.21 1.87.87 2.33.66.07-.52.28-.87.51-1.07-1.78-.2-3.64-.89-3.64-3.95"
            + " 0-.87.31-1.59.82-2.15-.08-.2-.36-1.02.08-2.12 0 0 .67-.21 2.2.82.64-.18 1.32-.27"
            + " 2-.27s1.36.09 2 .27c1.53-1.04 2.2-.82 2.2-.82.44 1.1.16 1.92.08 2.12.51.56.82"
            + " 1.27.82 2.15 0 3.07-1.87 3.75-3.65 3.95.29.25.54.73.54 1.48 0"
            + " 1.07-.01 1.93-.01 2.2 0 .21.15.46.55.38A8.013 8.013 0 0 0 16 8c0-4.42-3.58-8-8-8z\"/>");
    html.append("</svg></div>");
    html.append("<h1>Sign in to GitHub</h1>");
    if (errorMessage != null && !errorMessage.isBlank()) {
      html.append("<p class=\"error\" role=\"alert\">").append(escape(errorMessage)).append("</p>");
    }
    html.append("<form method=\"post\" action=\"/mock/github/login/oauth/authorize\">");
    html.append("<input type=\"hidden\" name=\"client_id\" value=\"")
        .append(escape(clientId))
        .append("\">");
    html.append("<input type=\"hidden\" name=\"redirect_uri\" value=\"")
        .append(escape(redirectUri))
        .append("\">");
    html.append("<input type=\"hidden\" name=\"state\" value=\"")
        .append(escape(state))
        .append("\">");
    html.append("<input type=\"hidden\" name=\"response_type\" value=\"")
        .append(escape(responseType))
        .append("\">");
    if (codeChallenge != null && !codeChallenge.isBlank()) {
      html.append("<input type=\"hidden\" name=\"code_challenge\" value=\"")
          .append(escape(codeChallenge))
          .append("\">");
    }
    if (codeChallengeMethod != null && !codeChallengeMethod.isBlank()) {
      html.append("<input type=\"hidden\" name=\"code_challenge_method\" value=\"")
          .append(escape(codeChallengeMethod))
          .append("\">");
    }
    html.append("<label for=\"login\">Username or email address</label>");
    html.append(
        "<input id=\"login\" name=\"login\" type=\"text\" autocomplete=\"username\" required");
    if (loginValue != null && !loginValue.isBlank()) {
      html.append(" value=\"").append(escape(loginValue)).append("\"");
    }
    html.append(">");
    html.append("<label for=\"password\">Password</label>");
    html.append(
        "<input id=\"password\" name=\"password\" type=\"password\""
            + " autocomplete=\"current-password\" required>");
    html.append("<button type=\"submit\">Sign in</button>");
    html.append("<button class=\"cancel\" type=\"submit\" name=\"cancel\" value=\"1\"");
    html.append(
        " style=\"display:block;width:100%;margin-top:1rem;padding:0;border:0;background:transparent;");
    html.append("color:#0969da;font-size:0.875rem;cursor:pointer;\">Cancel</button>");
    html.append("</form>");
    html.append(
        "<p class=\"hint\">Mock GitHub (AUTH_GITHUB_MODE=mock). Use credentials from"
            + " demo_mock_login.</p>");
    html.append("</main></body></html>");
    return html.toString();
  }

  public static String errorPage(String message) {
    return "<!DOCTYPE html><html><body><h1>OAuth error</h1><p>"
        + escape(message)
        + "</p></body></html>";
  }

  private static String escape(String value) {
    if (value == null) {
      return "";
    }
    return value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;");
  }
}
