<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="java.util.*"%>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.Chart" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="breakfixmetrics" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2063135,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<div class="resultdata">
<%
String scookie = PaasContext.getSource(ServletUtils.getCookie(request, PaasContext.SOURCE));
%>

<div class="container">
	<div class="row">
		<div class="span12">
			
            <% if (true) { %>
			    <div class="content-box map-box" style="height:360px !important">
				<div class="content-box-header">
						SKU Assets HW Fault Rate During Last 60 Days
				</div>
				<div class="row-fluid">
                    <% Chart.chartSkuFailure(scookie, out, 300, true); %>
				</div>
			    </div>
            <% } %>
            
            
            <% if (true) { %>
			    <div class="content-box map-box" style="height:360px !important">
				<div class="content-box-header">
						SKU Assets Breakfix Rate During Last 60 Days
				</div>
				<div class="row-fluid">
                    <% Chart.chartSkuFailure(scookie, out, 300, false); %>
				</div>
			    </div>
            <% } %>
            
            

		</div>
	</div>
</div>
<script>
$(function() {
	$(".dialMaintenance").knob({
		readOnly: true,
		min:0,
		max:100
	});
	
	$(".dialTicketed").knob({
		readOnly: true
	});

	 $( ".animated" ).each(function() {
		var num = new Number(this.value);
		num=parseFloat(num.toPrecision(2));
        $(this).val(num);
	}); 
});
</script>

</div>
<%@include file="../apifooter.jsp"%>
