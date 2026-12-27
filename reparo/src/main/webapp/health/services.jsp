<%@page import="java.util.*"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.config.Health" %>

<!-- Health Overview Div	 -->
<div class="content-box health-box">
    <div class="content-box-header">
            <span style="float:left;margin-left:20px"><small>
            <%=StringUtils.defaultString(PaasContext.getStatus("peers.health", ""))%>
            <% if (!StringUtils.isBlank(PaasContext.getStatus("cpu.average.usage", ""))) { %>
                &nbsp; <small>(
                <%=PaasContext.getStatus("cpu.average.usage", "")%> CPU,
                <%=PaasContext.getStatus("memory.average.usage", "")%>,
                <%=PaasContext.getStatus("threads.average.usage", "")%> Threads)</small>
            <% } %>
            </small></span>

            <span style="float:right;margin-right:20px"><small>
            <a href="/health/runbook.jsp">Run Book</a>
            </small></span>
            Health Overview
    </div>
    <div style="padding:15px 0 0 18px" class="row-fluid">
    <%
        int count = 0;
        List<Integer> outages = PaasContext.getOutageCodes();
        String iconClass="";
        String buttonClass="";
        for (int outage : Health.OUTAGES) { 
            if (outages == null || !outages.contains(outage)) {
                iconClass = "icon-thumbs-up";
                buttonClass = "btn-success";
            } else {
                iconClass = "icon-thumbs-down";
                buttonClass = "btn-danger";
            }
                    
            String key = PaasContext.getProperty("ctx.outage." + 
                outage + ".name", "Uncategorized");
            if ("MMI".equals(key) && PaasContext.isSiteOutage()) {
                iconClass = "icon-thumbs-down";
                buttonClass = "btn-danger";
            }
   %> 
            <div class="span2"><a href="/health/runbook.jsp?#<%=key%>"><button class="btn btn-mini <%= buttonClass %>"> <i class="<%=iconClass%> icon-white"></i></button> <%=key%></a></div>
   <% 
            count++;
            if (count >= 5) {
                out.write("</div><div style='padding-left:18px' class='row-fluid'>");
                count = 0;
            }
        }

        if (PaasContext.isHealthy()) {
            iconClass = "icon-thumbs-up";
            buttonClass = "btn-success";
        } else {
            iconClass = "icon-thumbs-down";
            buttonClass = "btn-danger";
        }
    %>
        <div class="span2"><a href="/health/runbook.jsp"><button class="btn btn-mini <%= buttonClass %>"> <i class="<%=iconClass%> icon-white"></i></button> Reparo</a></div>
    </div>
</div>
