<%@page import="com.ebay.cloud.reparo.api.data.PaasResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.PaasStatus" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<div id="DataResults"></div>
<div id="SupplementalResults"></div>
</div></div>
<%@include file="api.jsp"%>
<%@include file="footer.jsp"%>
</div>
<%
PaasResponse fresponse = (PaasResponse)pageContext.findAttribute("it");
if (fresponse != null) {
    PaasStatus fstatus = fresponse.getStatus();
    if (fstatus != null) {
        if (fstatus.getStatusCode() != PaasStatus.OK) {
%>
            <script type="text/javascript">
            handleError("<%=fstatus.getMessage()%>");
            </script>
<%
        } else {
        	if(StringUtils.isNotBlank(fstatus.getRedirectMessage())) {
%>
                <script type="text/javascript">
                handleSuccess("<%=fstatus.getRedirectMessage()%>");
                </script>
<%        		
        	}
        }
        if (fstatus.isSiteOutage()) {
%>
            <script type="text/javascript">
            notifyOutage();
            </script>
<%
        }
        if (!fstatus.isHealthy() ||
            !StringUtils.isBlank(fstatus.getOutageMessage())) {
%>
            <script type="text/javascript">
            handleAlert("<%=fstatus.getOutageMessage()%>");
            </script>
<%
        }
    }
}
%>
<script type="text/javascript">
$(function ()  { 
    $("[rel=popover]").popover({ trigger: "hover" });
});  

REPAROUTIL.showScroll();
$(function() {
	$('.scrollup').click(function(){
	    $("html, body").animate({ scrollTop: 0 }, 600);
	    return false;
	});
	$('.scrolldown').click(function(){
	    $("html, body").animate({ scrollTop: $(document).height() }, 600);
	    return false;
	});
    $('window').on("unload", function(){
        $('body').removeClass('loading');
    });
});
</script>
<a href="#" class="scrolldown" title="Scroll Down">Scroll Down</a>
<a href="#" class="scrollup" title="Scroll Up">Scroll Up</a>
</body>
</html>
