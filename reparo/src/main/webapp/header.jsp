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
                <a href="/reparo/overview"><button type="button" class="btn btn-medium reparo">Reparo</button></a>
                <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %> 
                	<a href="/reparo/opsview/lumos"><button type="button" class="btn btn-medium lumos">Lumos</button></a>
                <% } %>
            </span>
        <% } else { %>
            <a class="reparo-brand" href="/reparo/overview">Reparo</a>
        <% } %>
        <% if(!StringUtils.isBlank(username)) { %>
            <!-- 
            <div class="search-header">
            <form class="search-form" name="SearchForm" onsubmit="doSearch();return false;">
            <a href="#" id="searchPop" rel="popover" data-placement="bottom" data-content="You can search by Rack, Asset, Application, IP or hostname. Periodically all elements of the cloud are indexed allowing for realtime search and jumping right to the desired service or instance. You can use the google-style filters: rack:, asset:, server:, vm:, app:, or inst: to filter on particular types of elements (i.e. app:cmpaas)." data-original-title="Universal Search"><i class="icon-question-sign icon-white"></i></a>
            <input id="Search" type="text" class="input-xlarge" name="Search" placeholder="rack, asset, app, fqdn or IP" value=""/>
            <span class="add-on"><i class="icon-search icon-white"></i></span>
            </form>
            </div> 
            -->

            <div class="pull-right">
            <% 
                List<String> sources = PaasContext.getListProperty("indexer.sources");
                if (sources != null && sources.size() > 1) {
                %>
                    <div class="btn-group">
                    <a style="font-size:12px" class="source-toggle btn btn-mini dropdown-toggle" data-toggle="dropdown" href="#">
                        <i class="icon-filter"></i>
                            <span style="font-size: 12px;"><%=src%></span>
                            <span class="caret"></span>
                    </a>
                    <ul class="dropdown-menu" role="menu">
                        <% 
                        for (String source : sources) {
                            if (source.equalsIgnoreCase(src)) {
                                continue;
                            }
                        %>
                            <li><a onClick="changeSource('<%=source%>');" href="#"><%=source%></a></li>
                        <% } %>
                    </ul>
                    </div>
            <%
                }
            %>
            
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
    <row class="row-fluid hide" id="SearchData">
    <div id="SearchContent">
        <div style="width:100%;padding:4px;margins:0;background:#ffffff">
        <span style="float:right"><span id="SearchTime"></span> <a id="SearchBtn" class="btn btn-inverse btn-mini" href="#" onClick="hideContainer('SearchData');">&times;</a></span>
        <h4>Reparo Search</h4>
        </div>
        <div id="SearchResults"></div>
    </div>
    </row>
<%@include file="work.jsp"%>
<script type="text/javascript">
    $(document).ready(function(){
        $('.source-toggle').click(function(e) {
            $(this).toggleClass('loading disabled');
            $('.source-toggle a').dropdown("toggle");
        });
        $('.user-toggle').click(function(e) {
            $(this).toggleClass('loading disabled');
            $('.user-toggle a').dropdown("toggle");
        });
        var newFeatureDoms = $('.new-feature');
        if(newFeatureDoms){
            $('.new-feature').each(function(){
                var startDate = $(this).attr('start');
                if(startDate){
                    startDate = new Date(startDate);
                    today = new Date();
                    var timeDiff = today.getTime() - startDate.getTime();
                    var diffDays = Math.ceil(timeDiff / (1000 * 3600 * 24));
                    if(diffDays>30){
                        $(this).css("visibility", "hidden");
                    }
                }

            })
        }
    });
    function changeSource(value) {
        REPAROUTIL.setCookie("<%=PaasContext.SOURCE%>", value, 730, "/");
        window.location.reload();
    }
</script>

