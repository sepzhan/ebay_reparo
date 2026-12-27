<%@page import="java.util.List" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.opsview.OpsviewManager" %>
<%@page import="com.ebay.cloud.reparo.index.IndexManager" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="org.apache.commons.lang.StringEscapeUtils" %>
<%@page import="com.ebay.cloud.reparo.auth.AuthManager" %>
<!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.0 Strict//EN" "http://www.w3.org/TR/xhtml1/DTD/xhtml1-strict.dtd">
<html><head><title>Reparo Dashboard</title>
    <meta name="author" content="Tod Sambar" />
    <meta http-equiv="content-type" content="text/html; charset=UTF-8">
    <link rel="shortcut icon" href="/img/<%=PaasContext.getBuildId()%>/favicon.ico" type="image/vnd.microsoft.icon" />
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/bootstrap.min.css"/>
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/bootstrap-responsive.min.css"/>
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/reparo.css"/>
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/jquerysteps.css"/>
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/font-awesome-4.5.0/css/font-awesome.min.css"/>
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/tooltipster.css" />
    <link rel="alternative" type="application/rss+xml" href="/reparo/rss/*" title="Reparo Activity Feed" />
    <script src="/js/<%=PaasContext.getBuildId()%>/jquery-3.6.0.min.js"></script>
	<script src="/js/<%=PaasContext.getBuildId()%>/jquery-migrate-3.3.2.min.js"></script>
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/jquery-ui.css"/>
    <script src="/js/<%=PaasContext.getBuildId()%>/bootstrap.min.js"></script>
    <script src="/js/<%=PaasContext.getBuildId()%>/highcharts-6.0.7.js"></script>
    <script src="/js/<%=PaasContext.getBuildId()%>/knob.js"></script>
    <script src="/js/<%=PaasContext.getBuildId()%>/nav.js"></script>
    <script src="/js/<%=PaasContext.getBuildId()%>/position.js"></script>
    <script src="/js/<%=PaasContext.getBuildId()%>/jquery.tooltipster.min.js"></script>
</head>
<%
String src = PaasContext.getSource(ServletUtils.getCookie(request, PaasContext.SOURCE));
String username = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
String active = "reparo-active";
String uri = request.getRequestURI();
if (uri != null && uri.indexOf("/opsview") >= 0) {
    active = "lumos-active";
}
%>
<body>
    <div class="reparo-header <%=active%>">
        <!--<img height="225" width="72" border="0" src="/img/<%=PaasContext.getBuildId()%>/c3.png"> -->
        <% if (OpsviewManager.OPSVIEW_UI_ENABLE) { %>
            <span class="btn-group inline">
                Reparo                
            </span>
        <% } else { %>
            <a class="reparo-brand" href="/reparo/overview">Reparo</a>
        <% } %>
        <% if(!StringUtils.isBlank(username)) { %>
            

            <div class="pull-right">
           
            
            <% 
            	boolean isSU = AuthManager.getInstance().isSUWithoutCache(username);                
                if (true) {
                %>
	                <div class="btn-group">                
	                <a style="font-size:12px" class="user-toggle btn btn-mini dropdown-toggle" data-toggle="dropdown" href="#">
	                    <i class="icon-user"></i>
	                    <span style="font-size: 12px;"><%=username%></span>
	                    <span class="caret"></span>
	                </a>
	                <ul class="dropdown-menu" role="menu">
	                    <li><a href="/?logout=true">Sign Out</a></li>
	                </ul>
	                </div>
                <%
                }else{
            %>
	                <div class="btn-group">                
	                <a style="font-size:12px" class="user-toggle btn btn-mini dropdown-toggle" data-toggle="dropdown" href="#" >
	                    <i class="icon-user"></i>
	                    <span style="font-size: 12px;"><%=username%></span>
	                    
	                </a>
	              
	                </div>
              <%
                }
            %>
            </div>
        <% } else { %>
            <span class="reparo-subtitle reparo-login" style="color:white">
            You are logged out. <!-- Please login  <a style="text-decoration:none;border-bottom:1px solid white;color:white" href="/">HERE</a>.  -->
            </span>
        <% } %>
    </div>

<div style="min-height:60vh; display:flex; align-items:center; justify-content:center; padding:24px; text-align:center;">
    <div style="font-size:28px; font-weight:bold; line-height:1.4;">
        PLEASE USE <a href="https://reparo.muse.vip.ebay.com" target="_blank" rel="noopener noreferrer">reparo.muse.vip.ebay.com</a> FOR ALL REPARO OPERATIONS
    </div>
    
</div>
<%@include file="../footer.jsp"%>


</body>
</html>