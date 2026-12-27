<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>

<% String header = request.getParameter("header"); %>
    <div class="row-fluid" style="display:table;width:100%">
        <% if ("job".equals(header)) { %>
            <jsp:include page="helpers/jobnav.jsp"/>
        <% } else { %>
            <jsp:include page="helpers/nav.jsp"/>
        <% } %>
    </div>
    <div class="row-fluid" style="display:table;width:100%">
        <div class="row-fluid">
            <div class="span2" id="adminnav">
                <div style="padding: 0;">                    
                    <div class="well" style="padding: 4px 0;">
                    <ul class="nav nav-list">
                     <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)) || PaasContext.getSetProperty("maf.tools.accesslist").contains((String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME))) { %>
                         <li class="nav-header<%="maf".equals(header) ? " active" : ""%>"><a href="/dashboard/maf/index.jsp"> MAF Tools</a></li>
                     <% } %>
                     <% if (false && "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                         <li class="nav-header<%="inventorymanagement".equals(header) ? " active" : ""%>"><a href="/dashboard/inventorymanagement/index.jsp">IH4WS Inventory</a></li>
                     <% } %>                                     
                    </ul>
                    </div>
                </div>
                <br/><small>
                <% if (request.getAttribute(LoginUtil.AUTH_COOKIE_NAME) != null) { %>
                    User: <%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%><br/>
                    Role: <%=(String)request.getAttribute(LoginUtil.AUTH_ROLE)%><br/>
                    <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) { %>
                        Super User<br/>
                    <% } %>
                <% } else { %>
                    User: Unauthenticated<br/>
                <% } %>
                </small>
            </div>
            <div class="span10" id="result-data-div">

<script type="text/javascript">
    savedList.init();
    feedList.init();
</script>
