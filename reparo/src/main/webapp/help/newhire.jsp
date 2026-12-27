<%@include file="/header.jsp"%>
<div class="container-fluid">
    <h3>New Hire Self-Study</h3>
    <p/>
    The questions below are meant to guide a new member of the Reparo team
    through the system.  The goal is to ensure that you have an understanding
    of the reparo project and eBay cloud operations in general prior to altering 
    any code.  This is <i>not a group exercise</i>.  Before beginning to answer
    these questions, you should have to code checked out and the service built and
    running in dev mode on your laptop. <b>If you need assistance, Google it!</b>
    Virtually all of the components of this service and libraries used are
    open source with a rich set of documentation and forums on the web to
    assist with any questions.  Please exhaust every avenue Google makes
    available to you.  A team member will review your answers to the
    questions below <i>in person, at a whiteboard</i> and assist with any areas you do
    not understand or were not able to learn sufficiently.  This is not meant
    to be a test or meant to be punitive, it's a learning experience for both
    yourself and the existing folks on the team -- if you can't figure out an
    answer to one of the following questions, we clearly need to provide more
    documentation!
    <ul>
    <br/><li> Have you read through the documentation included with the product?</li>
    <br/><li> What is IPMI used for (hint: it's a protocol)?
    You should come across LOM and BMC in your investigations, make sure to understand
    what these are; reparo relies heavily on these facilities.</li>
    <br/><li> What is the Quartz scheduling engine used for?  
    In preparo, how are tasks put together to build reparo jobs?  Be prepared to walk
    through the RebootJob and explain how it works from scheduling through job completion.</li> 
    <br/><li> What is the java concurrent Future layer used for in reparo? 
    Identify 3 places it's used in the code and explain why it's used in BMCTools.java
    (hint: what does it stop from happening)  Note: In addition to learning about
    the Future wrapper, it's imporant you know how to search through code, so if you
    don't know how to use grep or Eclipse to search code, please learn this skill
    before you consider this question answered.</li>
    <br/><li> Open Stack forms the foundation for Open Stratus.  At a high level, what 
    is Open Stack and why would a company like eBay use it?</li>
    <br/><li> What does it mean to have "movable workloads"?  This cloud computing concept 
    is important for performing technical refresh, geographic distribution of applications,
    flex up and down of services, software patching and repair of faulty hardware without 
    noticable downtime to eBay customers. Explain how this cloud concept is used in
    practice to patch a server. (Ok, this one is hard if you're new to cloud computing, 
    but spend 30 minutes googling it at least.)</li>
    <br/><li> Here's an Asset in reparo: 
        <blockquote>
        https://www.reparo.stratus.ebay.com/reparo/assets/PHX%3APHX02%3A03-150%3A02%3A01/ASSET00258935
        </blockquote>
        This same asset is represented in ODB via:
        <blockquote>
        http://cloud-odb-api.vip.phx.ebay.com/jodbweb/search.do?query=ASSET00258935
        </blockquote>
        Go through the ODB Asset and it's associated objects and explain where the data on
        the Reparo Asset page comes from in the ODB model.  Be prepared to explain
        the following objects (at least): ODB::Rack, ODB::Asset, ODB::Node::LOM, 
        ODB::Node::Server, ODB::Asset::VM</li>
    <br/><li> What's the difference between an Asset and a Node Server?  (hint: re-review the
        previous question if you have difficulty).</li>
    <br/><li> Here's an example of Asset diagnostics:
        <blockquote>
        https://www.reparo.stratus.ebay.com/reparo/diagnostics/PHX%3APHX02%3A03-150%3A02%3A01/ASSET00258935
        </blockquote>
        Explain how that web page is "painted" starting with the server URL (API layer), 
        through the classes used to construct the response and finally, the JSP output.  
        To explain this in detail, you should understand and be able to explain the following:
        <ul>
        <br/><li> What is Jersey and how is it used?</li>
        <br/><li> If you wanted that same page above to output in JSON rather than HTML, how would you change the URL? (hint: review PaasResponse.java)</li>
        <br/><li> What does FaultReport.java do?  Specifically, how are diagnostics collected and
        how are the suggested action(s) configured?</li>
        <br/><li> If asked to add a new diagnostics component, i.e. MemoryCheck, what are all
        the places in the code you would change including UI?</li>
        </ul>
        </li>
    <br/><li> What are ODB::ApplicationService and ODB::ServiceInstance?  Here's an example:
    <blockquote> 
    http://cloud-odb-api.vip.phx.ebay.com/jodbweb/search.do?query=reparo-app:ENVadohbtoj7vk0
    </blockquote> 
    If you walk down an Application Server to Service Instance, then RunsOn can you figure
    out how this "logical" side links to the "physical" ODB::NodeServer?  To help understand
    these cloud elements you might try our internal QuickSearch:
    <blockquote>
    http://quicksearch.corp.ebay.com/
    </blockquote></li>
    <br/><li> Twitter/Bootstrap is used for all of our UI.  All engineers <b>must</b> be able to
    do both back-end server work and front-end UI work.  The policy of the reparo project
    is that if there isn't a UI component for a backend service to at the very least
    monitor it's actions, then the service isn't necessary.  If you are not familiar with
    HTML/CSS spend a day learning and specifically, learn how to use Chrome's "Inspect Element"
    interface.  Be prepared to demonstrate how to use "Inspect Element" to show how the
    buttons at the top of the Racks page are created:
    <blockquote>
    https://www.reparo.stratus.ebay.com/reparo/racks
    </blockquote></li>
    <br/><li> All configurations in Reparo comes from the class PaasContext.java.  This class
    loads configuration at startup from <i>resources/config</i>.  Explain the loading
    order of properties when the server starts in <i>dev</i> mode.  Specifically, the
    Quartz engine starts and runs in-memory rather than using a database.  How does the
    property loading order affect this configuration and what are the <b>3 files</b>
    that you could change to alter Quartz to run using a mysql database when starting
    in dev mode?</li> 
    </ul>
    <%@include file="/footer.jsp"%>
</div>
</body>
</html>
