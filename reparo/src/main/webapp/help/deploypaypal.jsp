<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.index.IndexManager" %>

<%@include file="/header.jsp"%>
<div class="container-fluid">
    <h3>Deploy PayPal Reparo Instance</h3>
    The Reparo instance on PayPal is a single instance running in-memory (no DB).
    To deploy a new build to PayPal, perform the following steps:
    <p/>
    <ul>
    <li> On corp network, download the latest build from the cronus repo
        <blockquote>
        wget http://cronus-srepo.vip.ebay.com/packages/reparo-1.0.383.ubuntu.cronus
        </blockquote>
    </li>
    <li>SCP the reparo build to the bastion host:</li>
        <blockquote>
        scp reparo-1.0.383.ubuntu.cronus slc-bastion:.<br/>
        &nbsp; &nbsp; <i>Important: Make sure to use your &lt;pin&gt; + hard token</i>
        </blockquote>
    </li>
    <li> Login to the bastion host and SCP the cronus build to the Reparo server
        <blockquote>
        ssh slc-bastion<br/>
        &gt; scp reparo-1.0.383.ubuntu.cronus chd01poc001.chd.paypal.com:.<br/>
        </blockquote>
    </li>
    <li>Login to the production Reparo instance and copy the cronus package to the deploy directory
        <blockquote>
        ssh chd01poc001.chd.paypal.com<br/>
        &gt; cp reparo-1.0.383.ubuntu.cronus /ebay/cronus/manifests/active/reparo
        <blockquote>
    </li>
    <li>Stop the existing instance, backup the indexes and remove the old code
        <blockquote>
        &gt; cd /ebay/cronus/manifests/active/reparo/cronus/scripts<br/>
        &gt; ./shutdown<br/>
        &gt; cp /ebay/cronus/manifests/active/reparo/apache-tomcat/indexes/* /ebay/cronus/manifests/indexes/.<br/>
        &gt; cd /ebay/cronus/manifests/active/reparo<br/>
        &gt; rm -rf apache-tomcat cronus ipmitool logs memcached reparo.war<br/>
        &gt; tar xvf reparo-1.0.383.ubuntu.cronus<br/>
        &gt; cp /ebay/cronus/manifests/indexes/* /ebay/cronus/manifests/active/reparo/apache-tomcat/indexes/. <br/>
        &gt; cd cronus/scripts<br/>
        &gt; ./activate<br/>
        &gt; ./startup paypal<br/>
        &gt; cd /ebay/cronus/manifests/active/reparo<br/>
        &gt; chmod -R 777 .<br/>
        <blockquote>
    </li>
    <li><b>Reparo should be running!</b></li>
    <li>Connect to production reparo via your browser and verify it's running.</li>
    <li>Go to the admin console and enable the Indexer Shark and Discovery Shark.</li>
    </ul>
    <h3>PayPal Production Login</h3>
    Reparo engineers need PayPal production login access.  Use the following
    URL and login with your RSA token and request PayPal production access if 
    you have not done so:<br/>
    <blockquote>
    https://am-vip.slc.paypal.com/opensso/UI/Login?realm=paypal&goto=https%3A%2F%2Fidm-vip.slc.paypal.com%3A443%2Fidm%2Fuser%2Flogin.jsp&gx_charset=UTF-8<br/><br/>
    <b>Role Request Process</b><br/>
    <i>Select PayPal Production and the following roles:</i> Developers, unixeng
    </blockquote>
    <h3>PayPal Bastion Host config</h3>
    To make SSHing into the PayPal bastion host easier, add the following lines to your
    <b>~/.ssh/config</b> file:
    <blockquote><pre>
Host slc-bastion
        Hostname 10.74.100.23
        forwardagent yes
        gatewayports yes
        DynamicForward 17778
        ServerAliveInterval 30
        Compression yes
        CompressionLevel 4
        Port 22

Host phx-bastion
        Hostname 10.190.75.14
        forwardagent yes
        gatewayports yes
        DynamicForward 17779
        ServerAliveInterval 30
        Compression yes
        CompressionLevel 4
        Port 22

Host *.slc04.ebayc3.net
        ProxyCommand connect-proxy -4 -w 14 -S 127.0.0.1:17778 %h %p

Host *.slc04.ebayc3.com
        ProxyCommand connect-proxy -4 -w 14 -S 127.0.0.1:17778 %h %p

Host *.slc.paypal.com
        ProxyCommand connect-proxy -4 -w 14 -S 127.0.0.1:17778 %h %p

Host *.phx.paypal.com
        ProxyCommand connect-proxy -4 -w 14 -S 127.0.0.1:17779 %h %p

Host *.chd.paypal.com
        ProxyCommand connect-proxy -4 -w 14 -S 127.0.0.1:17779 %h %p
</pre></blockquote>
    </blockquote>
    <h3>FireFox PayPal Bastion Host Proxy</h3>
    To make connecting to Reparo via Firefox available from corp.  You must SSH into
    the slc-bastion host and have FireFox settings as follows:
    <blockquote> 
    <b>Preferences -&gt; Advanced -&gt; Networking -&gt; Settings</b><br/>
    <img src="firefox.png">
    </blockquote> 
    <%@include file="/footer.jsp"%>
</div>
</body>
</html>
