<%@page import="java.sql.*" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.db.DBManager" %>
<%@page import="com.ebay.cloud.reparo.db.mongo.data.MongoDataDaoManager" %>
<%@page import="com.ebay.cloud.reparo.util.ConverterUtils" %>
<%@page import="com.ebay.cloud.reparo.scheduler.SchedulerManager" %>
<%@page import="com.ebay.cloud.reparo.scheduler.SchedulerType" %>
<%@include file="nav.jsp"%>
<div id="page">
<h2>Mysql DB</h2>

    <table class="table table-bordered table-striped table-condensed"><tbody>
    <tr><td style="width:20%">JDBC URL</td><td><%=PaasContext.getProperty("Jobsched.ds.jdbcurl")%></td></tr>
    <tr><td>User</td><td><%=PaasContext.getProperty("Jobsched.ds.jdbcuid")%></td></tr>
    <tr><td>DB</td><td><%=PaasContext.getProperty("Jobsched.ds.jdbcdb")%></td></tr>
    <tr><td>Cluster Setup</td><td>DB cluster uses <a target=_blank href="https://wiki.vip.corp.ebay.com/display/mpdba/Galera%20Cluster%20for%20MySQL">Galera</a></td></tr>
    </tbody></table>
<%
    if (DBManager.getInstance().isEnabled()) {
        Connection conn = null;
        Statement stmt = null;

        try {
            conn = DBManager.getInstance().getConnection();
            stmt = conn.createStatement();
            ResultSet rs = stmt.executeQuery("show table status from " + 
                PaasContext.getProperty("Jobsched.ds.jdbcdb"));
            %>
                <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
                <thead><tr><th></th><th>Table</th><th>Rows</th><th>Size</th></tr></thead><tbody>
            <%
            long total = 0;
            int row = 0;
            while (rs.next()) {
                row++;
                total += rs.getLong("Data_length") + rs.getLong("Index_length");
            %>
                <tr><td><%=row%><td nowrap><%=rs.getString("Name")%></td>
                    <td><%=rs.getInt("Rows")%></td>
                    <td><%=ConverterUtils.readableSize(rs.getLong("Data_length") + rs.getLong("Index_length"), true)%></td></tr>
            <%
            }
            %>
            </tbody></table>
            <h4>Total DB Usage: <%=ConverterUtils.readableSize(total, true)%></h4><br/>
            <%
            rs.close();
        } catch(Exception e) {
            out.write("Failure querying DB: " + e.getMessage());
        } finally {
            try {
                if (stmt!=null)
                    stmt.close();
            } catch (Exception se) {
                //ignore
            }
            try{
                if (conn!=null)
                    conn.close();
            } catch(SQLException se) {
                out.write("Failure closing DB connection: " + se.getMessage());
            }
        }
    } else {
        out.write("DB Manager not enabled.");
    }
%>


<h2>MongoDB</h2>

	<table class="table table-bordered table-striped table-condensed">
		<tbody>
			<tr>
				<td style="width: 20%">Server Address</td>
				<td><%=PaasContext.getProperty("Jobsched.v2.datastore.hostnames")%></td>
			</tr>
			<tr>
				<td>User</td>
				<td><%=PaasContext.getProperty("Jobsched.v2.datastore.username", "reparo_orch")%></td>
			</tr>
			<tr>
				<td>DB</td>
				<td><%=PaasContext.getProperty("Jobsched.v2.datastore.database", "reparo_orch")%></td>
			</tr>
			<tr>
				<td>Cluster Status</td>
				<td>
					<%
						if (SchedulerManager.getSchedulerType() == SchedulerType.LOCAL_SCHEDULER && MongoDaoManager.instance().isEnabled()) {
							try {
								String clusterDesp = MongoDaoManager.instance().getClusterDescription();
					%>
					<div class="cluster-desp-div">
					<pre><%=clusterDesp%></pre>
					</div> <%
						 	} catch (Exception e) {
						 			out.write("No MongoDB Cluster Status Found: " + e.getMessage());
						 		}
						 	} else {
						 		out.write("MongoDB Manager not enabled.");
						 	}
						 %>
				</td>
			</tr>
		</tbody>
	</table>
	
<h2>MongoDB for data</h2>

    <table class="table table-bordered table-striped table-condensed">
        <tbody>
            <tr>
                <td style="width: 20%">Server Address</td>
                <td><%=PaasContext.getProperty("mongo.data.datastore.hostnames")%></td>
            </tr>
            <tr>
                <td>User</td>
                <td><%=PaasContext.getProperty("mongo.data.datastore.username", "reparo_orch")%></td>
            </tr>
            <tr>
                <td>DB</td>
                <td><%=PaasContext.getProperty("mongo.data.datastore.database", "reparo_orch_prod")%></td>
            </tr>
            <tr>
                <td>Cluster Status</td>
                <td>
                    <%
                        if (MongoDataDaoManager.instance().isEnabled()) {
                            try {
                                String clusterDesp = MongoDataDaoManager.instance().getClusterDescription();
                    %>
                    <div class="cluster-desp-div">
                    <pre><%=clusterDesp%></pre>
                    </div> <%
                            } catch (Exception e) {
                                    out.write("No MongoDataDB Cluster Status Found: " + e.getMessage());
                                }
                            } else {
                                out.write("MongoDataDB Manager not enabled.");
                            }
                         %>
                </td>
            </tr>
        </tbody>
    </table>
</div>
<script type="text/javascript">
    $.tablesorter.addWidget({
        id: "indexCol",
        // format is called when the on init and when a sorting has finished
        format: function(table) {
            // loop all tr elements and set the value for the first column
            for(var i=0; i <= table.tBodies[0].rows.length; i++) {
                $("tbody tr:eq(" + (i - 1) + ") td:first",table).html(i);
            }
        }
    });
    $("#dTable").tablesorter({sortList: [[1,0]], widgets: ['indexCol']});
</script>

<script type="text/javascript">
	$(document).ready(function() {
		/* try {
			var clusterDesp = $("#clusterDespInput").val();
			$(".cluster-desp-div").html(syntaxJson(clusterDesp));
		} catch (e) {
		} */
	});

	function syntaxJson(data) {
		try {
			var json = JSON.parse(data);
			if (typeof json == 'object') {
				json = JSON.stringify(json, undefined, 2);
				return "<pre>" + json + "</pre>";
			}
		} catch (e) {
		}
		return "<pre>" + data + "</pre>";
	}
</script>
<%@include file="footer.jsp"%>
