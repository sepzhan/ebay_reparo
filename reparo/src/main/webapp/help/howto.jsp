<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.index.IndexManager" %>

<%@include file="/header.jsp"%>
<div class="container-fluid">
    <h3>How To</h3>
    <a name="DownloadIndexes"><h3>Download Indexes</h3></a>
    All indexes used by Reparo can be downloaded for use by other services.  These
    indexes are build nightly and include:
    <blockquote><b>
    <% 
    for (String index : IndexManager.INDEXES) { 
        out.write(index);    
        out.write(" ");    
    } 
    %>
    </b></blockquote><p/>
    To download in index, hit the URL: 
    <blockquote><b>
        <%=PaasContext.getProperty("indexer.sync.uri")%>?index=<i>indexname</i>
    </b></blockquote><p/>
    The top of each index file has the format for that particular index.  
    These are basically CSV files.
    <%@include file="/footer.jsp"%>
</div>
</body>
</html>
