<%@include file="/header.jsp"%>
<div class="container-fluid">
    <h3>Diagnostic Rules</h3>
    The remediation outcomes table identifies the tasks associated with a specific outcome.
    <br/>
    <table class="table table-bordered"><thead>
    <tr><th>Remediation Outcome</th><th>Job</th><th>Description</th></tr>
    </thead><tbody>
    <tr><td nowrap>HEALTHY</td><td>n/a</td>
        <td>Asset passed all diagnostic tests.</td></tr> 
    <tr><td nowrap>POWERCYCLE</td><td>PowerCycleJob</td>
        <td>For Chasis Power Off, attempt to bring up the server.</td></tr>
    <tr><td nowrap>RESETASSET</td><td>ResetAssetJob</td>
        <td>Managed asset that has failed provisioning and retry appropriate.<br/>
            <ul>
            <li> Delete compute</li>
            <li> Provision generic ubuntu compute</li>
            <li> Deprovision compute</li>
            <li> Return to healthy</li>
            </ul>
        </td></tr>
    <tr><td nowrap>BOOTSTRAPASSET</td><td>BootstrapAssetJob</td>
        <td>Unregistered asset failed to bootstrap and retry appropriate.<br/>
            <ul>
            <li> PXE boot MiniOs</li>
            <li> Monitor outcome</li>
            <li> Re-register rack on success</li>
            </ul>
        </td></tr>
    <tr><td nowrap>MIGRATE</td><td>MigrateAssetJob</td>
        <td>Migrate VMs off asset (flex up/down) and then open an SASRV ticket for backend services.</td></tr> 
    <tr><td nowrap>SASRVTICKET</td><td>OpenSASRV</td>
        <td>Open a Trace SASRV ticket for backend services.</td></tr> 
    <tr><td nowrap>JIRATICKET</td><td>OpenJira</td>
        <td>Open a Jira ticket with the PaaS team.</td></tr> 
    <tr><td nowrap>TICKETOPEN</td><td>n/a</td>
        <td>A Trace ticket is already open for this asset.</td></tr> 
    </tbody></table>
    <br/>
    The fault map outlines the condition(s) which result in one of the above remediation outcomes.  
    As soon as the conditions for an outcome are met, the subsequent rows in the table are ignored.
    <br/>
    <table class="table table-bordered"><thead>
    <tr><th>Fault</th><th>Conditions</th><th>Outcome</th><th>Description</th></tr>
    </thead><tbody>
    <tr><td nowrap>CASSINIADMIN</td>
        <td>computetype == cassini</td>
        <td>n/a</td>
        <td>The asset is exclusively managed by Cassini administrators.</td></tr>
    <tr><td nowrap>HADOOPADMIN</td>
        <td>computetype == hadoop</td>
        <td>n/a</td>
        <td>The asset is exclusively managed by Hadoop administrators.</td></tr>
    <tr><td nowrap>VOYAGERADMIN</td>
        <td>computetype == voyager</td>
        <td>n/a</td>
        <td>The asset is exclusively managed by Voyager administrators.</td></tr>
    <tr><td nowrap>ZOOMADMIN</td>
        <td>computetype == zoom</td>
        <td>n/a</td>
        <td>The asset is exclusively managed by Zoom administrators.</td></tr>
    <tr><td nowrap>STRATUSMODEL</td>
        <td>n/a</td>
        <td>JIRATICKET</td>
        <td>The Stratus Model (ODB) is invalid (missing LOM, maxcapacity != 1 etc).</td></tr> 
    <tr><td nowrap>POWEROFF</td>
        <td>PowerCycleJob retries &lt; 2</td>
        <td>POWERCYCLE</td>
        <td>Chassis power off.</td></tr> 
    <tr><td nowrap>HARDWARE<br/>POWEROFF<br/>RAID<br/>IPMI<br/>LOM<br/>PING</td>
        <td>Unregistered || UsedCapacity == 0 || BareMetal</td>
        <td>SASRVTICKET</td>
        <td>Hardware fault identified.</td></tr> 
    <tr><td nowrap>HARDWARE<br/>POWEROFF<br/>RAID<br/>IPMI<br/>LOM<br/>PING</td>
        <td>EsxServer && VMCount > 0</td>
        <td>MIGRATE</td>
        <td>Hardware fault identified, ESX in use. Migrate so we can ticket.</td></tr> 
    <tr><td nowrap>DISKFULL</td>
        <td>Managed Asset</td>
        <td>SASRVTICKET</td>
        <td>Asset disks exceed 95%.</td></tr> 
    <tr><td nowrap>IAAS<br/>NETDB<br/>ODB</td>
        <td>Managed Asset<br/>UsedCapacity == 0<br/>ResetAssetJob retries &lt; 3</td>
        <td>RESETASSET</td>
        <td>IAAS or stratus infrastructure error occurred.</td></tr> 
    <tr><td nowrap>IAAS<br/>MINIOS</td>
        <td>Unregistered Asset<br/>BootstrapAssetJob retries &lt; 3</td>
        <td>BOOTSTRAPASSET</td>
        <td>MiniOS or Register Asset failed.</td></tr> 
    <tr><td nowrap>VCENTER</td>
        <td>Managed Asset<br/>n/a</td>
        <td>JIRATICKET</td>
        <td>VCenter error that could not be auto-remediated.</td></tr> 
    <tr><td nowrap>IAAS</td>
        <td>Managed Asset<br/>ResetAssetJob retries &gt; 2</td>
        <td>JIRATICKET</td>
        <td>IAAS or stratus infrastructure error occurred.</td></tr> 
    <tr><td nowrap>IAAS</td>
        <td>Unregistered Asset<br/>BootstrapAssetJob retries &gt; 2</td>
        <td>JIRATICKET</td>
        <td>IAAS or stratus infrastructure error occurred.</td></tr> 
    <tr><td nowrap>Default</td>
        <td>n/a</td>
        <td>JIRATICKET</td>
        <td>Unknown/unmapped fault occurred, default to Jira ticket.</td></tr> 
    </tbody></table>
    <br/><br/>
    * Managed assets are all assets with a faultdomain assigned.
    Assignment of a fault domain indicates the asset has completed the bootstrap process.<br/>
    * Unregistred assets are all assets without a faultdomain.
    Assignment of a fault domain is the final step of the bootstrap process.<br/>
    <%@include file="/footer.jsp"%>
</div>
</body>
</html>
