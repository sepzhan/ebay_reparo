<%@include file="/header.jsp"%>
<div class="container-fluid">
    <h3>Build and Deploy</h3>
    Building and deploying the Reparo service should use the following steps:
    <ul>
    <li>Start you local dev instance and go to console->Indexes and "Sync Production Indexes".</li>
    <li>Build off off our build tree http://d-sjn-sdsm.corp.ebay.com:8080/  (kick off Reparo-Build-Register).</li>
    <li>Use CMPAAS to deploy to QA<br/>
    https://cmpaas.vip.ebay.com/dashboard/appservice.jsp?appserviceid=/ENVaeal1y9helz4/reparo-app__ENVaeal1y9helz4
    </li>
    <li>Build the QA indexes in the following order: Typeahead, when done Ticket, Breakfix and Discovery in parallel.</li>
    <li>Verify QA looks good: http://phx5qa01c-d007.stratus.phx.qa.ebay.com:8080/<br/>
    I usually go through github to see the main areas folks changed in the previous week and click through those areas to make sure everything looks ok.
    </li>
    <li>Deploy to production
        <ul>
        <li>Send out a Remediation release notification via https://esnotify.corp.ebay.com/</li>
        <li>After deploying each server should contact it's peer list to retrieve
        a latest copy of the indexes.  Since deploys are done in a rolling fashion,
        there should always be at least one peer with a full list of indexes.</li>
        <li>Should auto-sync of indexes fail, go to a single Peer directly and upload 
        your saved local indexes for Typeahead, Breakfix and Discovery via the upload 
        links at the bottom of the indexes page.</li>
        <li>On the same Peer (after uploading), click rebuild the Tickets index</li>
        <li>On the same Peer click Rebuild Reports (must be done last)</li>
        <li>On the same Peer, click Deploy index on each of the indexes to push it's indexes to all servers.</li>
        </ul>
    </li>
    </ul>
    <%@include file="/footer.jsp"%>
</div>
</body>
</html>
