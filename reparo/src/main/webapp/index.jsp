<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="org.apache.commons.lang.StringEscapeUtils" %>
<% 
if (request.getAttribute(LoginUtil.AUTH_COOKIE_NAME) != null) {
    String location = "/reparo/overview";
    /*
    if (ServletUtils.hasCookie(request, "sl-reparo")) { 
        location = "/reparo/search/savelist";
    } else if (ServletUtils.hasCookie(request, "fl-reparo")) { 
        location = "/reparo/messaging/feedlist";
    }*/
    response.setStatus(response.SC_MOVED_TEMPORARILY);
    response.setHeader("Location", location);
    return;
}

%>
<%@include file="../header.jsp"%>
<script type="text/javascript">//<![CDATA[
$(window).on("load",
    function() {
        if ( $.browser.msie ) {
            $("#ieAlert").show();
        }
    });
//]]>
function changesubtypeoption(value) {
	$("#id_password").prop('disabled', value);
	$("#uname").prop('disabled', value);
	if(value){
		$("#id_password").hide();
		$("#passwordlabel").hide();
		$("#uname").hide();
	}else{
		$("#id_password").show();
		$("#uname").show();
		$("#passwordlabel").show();
	}
	
}
</script>
<div class="container-fluid">
    <img border="0" height="150" width="152" src="/img/reparologo.png" style="float:left; margin-right: 10px;">
    Stratus is the eBay cloud platform that enables on-demand provisioning
    and deployment of infrastructure, applications and monitoring.<br/>
    The Reparo service is a key component of eBay cloud that 
    enables the seamless operation of vertial platforms.
    Our customers can focus on provisioning and application deploy knowing 
    that Reparo's mission is to hide the underlying hardware and provide remediation 
    in support of technical refresh, hardware breakfix and service upgrades.  
    As we evolve, you can look forward to more proactive breakfix analysis and turnaround.  
    The foundations underlying Reparo are automation and insight.
    </p>
    <p>
    <b>Automation</b> - Processes requiring people to execute manual steps 
    repetitively will lead to trouble over time.  Reparo attempts to automate 
    any manual breakfix step that can be done by a computer, providing 
    consistency and repeatability.
    </p>
    <p>
    <b>Insight</b> - You can't support, understand, and improve what you 
    can't see.  Reparo serves as a visualization platform for the tools we use 
    to remediate servers and the monitoring systems we use to track the health 
    of our running applications.
    </p>
    <p>
    <i>Reparo: The Mending Charm is a charm that can seamlessly repair a broken object. (Harry Potter)</i>
    </p>
    <br style="clear:both"/>
    <table border="0" cellpadding="8" cellspacing="8" width = "100%" class="table-layout:fixed">
    <tr valign=top>
        <td width="30%">
            <div id="ieAlert" style="display:none" class="alert alert-error"><i class='icon-exclamation-sign'></i> Please use Safari, FireFox or Chrome.<br/>IE is not a supported browser.</div>
            <br/>
            <%
            String pg = request.getParameter("page");
            String error = ServletUtils.getCookie(request, LoginUtil.AUTH_COOKIE_ERROR);
            String statevalue = null;
            if (error != null) {
                out.write("<p><i class='icon-exclamation-sign'></i><font color='#990033'><b>");
                out.write(StringEscapeUtils.escapeHtml(error));
                out.write("</b></font></p>");
                LoginUtil.clearError(request, response);
            }
            %>
            <p>
            <form action="/sitesso/login" method="POST">
            <% if (pg != null && pg.startsWith("/")) { %>
            <input type="hidden" name="page" value="<%=pg%>">
            <% } %>
            
            <label for="ssologin" style="font-size: 15px;"><input style="vertical-align:top;" type="radio" id="ssologin" name="ssologin" value="ssologin" checked onchange="changesubtypeoption(true);"> <b>Site SSO Login</b></label>
            <label for="uname" style="font-size: 15px;"><input style="vertical-align:top;" type="radio" id="ssologin" name="ssologin" value="ssologin" onchange="changesubtypeoption(false);"> <b>Service Account Login</b></label>
            <input disabled style="display: none" type="text" class="span2" id="uname" name="<%=LoginUtil.USER_NAME%>" placeholder="start with _"/>
            <% if (PaasContext.getBooleanProperty("auth.tfa.enable", false)) { %> 
           		<label style="display: none" id="passwordlabel" for="id_password">Password</label>
            <%} else { %>
            	<label style="display: none" id="passwordlabel" for="id_password">Password</label>
            <% } %>
            <input disabled style="display: none" type="password" class="span2" id="id_password" name="<%=LoginUtil.PASSWORD%>"/>
            <br/><input class="btn btn-large btn-primary" type="submit" value="Login" />
            
            </form>
            </p>
            <b><i>Reparo is  
            <% if (PaasContext.isHealthy()) { %>
                <a href="/health/index.jsp"><font color="#006600">Healthy</font></a>
            <% } else { %>
                <a href="/health/index.jsp"><font color="#990000">Unhealthy</font></a>
            <% } %>
            </i></b>
        </td>
        <td width="70%" align="center">
            <b>Onboarding and Remediation Tutorial</b><br/>
            <video  width="640" height="480" poster="/help/Reparo.png" controls="controls">
            <source src="/help/Reparo.mp4" type="video/mp4" />
            <source src="/help/Reparo.ogv" type="video/ogg" />
            Your browser does not support the 'video' element.
            </video>
        </td></tr>
    </table>
    <br/>
    <%@include file="health/services.jsp"%>
    <script type="text/javascript">
    $(function() {
        document.getElementById('uname').focus()
    });
    
    </script>
    <%@include file="footer.jsp"%>
</div>
</body>
</html>
