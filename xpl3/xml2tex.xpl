<?xml version="1.0" encoding="UTF-8"?>
<p:declare-step xmlns:p="http://www.w3.org/ns/xproc"
  xmlns:c="http://www.w3.org/ns/xproc-step"
  xmlns:xs="http://www.w3.org/2001/XMLSchema"
  xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
  xmlns:map="http://www.w3.org/2005/xpath-functions/map"
  xmlns:dbk="http://docbook.org/ns/docbook"
  xmlns:mml="http://www.w3.org/1998/Math/MathML"
  xmlns:mml2tex="http://transpect.io/mml2tex"
  xmlns:xml2tex="http://transpect.io/xml2tex"
  xmlns:tr="http://transpect.io"
  version="3.0"
  name="xml2tex"
  type="xml2tex:convert">

  <p:documentation>
    Maintained XProc 3.0 entry for converting XML / Hub documents to LaTeX
    according to an xml2tex configuration on XML Calabash 3 and Saxon HE.
  </p:documentation>

  <p:import href="helpers.xpl"/>
  <p:import href="load-config.xpl"/>

  <p:input port="source" primary="true" content-types="xml">
    <p:documentation>The XML / Hub input document.</p:documentation>
    <p:document href="../example/example.xml"/>
  </p:input>

  <p:input port="conf" primary="false" content-types="xml">
    <p:documentation>The xml2tex configuration document.</p:documentation>
    <p:document href="../example/conf-hubcssa.xml"/>
  </p:input>

  <p:input port="paths" primary="false" content-types="xml">
    <p:documentation>
      Optional transpect c:param-set document supplying cascade paths
      (s9y1-path..s9y9-path) and XSLT parameters (including QName parameters).
    </p:documentation>
    <p:inline>
      <c:param-set/>
    </p:inline>
  </p:input>

  <p:input port="html2calstable-xslt" primary="false" sequence="true" content-types="xml">
    <p:documentation>
      Optional override stylesheet to convert HTML tables into CALS tables.
      When empty and HTML tables are present, the stylesheet is loaded via
      cascade / XML catalog.
    </p:documentation>
    <p:empty/>
  </p:input>

  <p:input port="additional-source" primary="false" sequence="true" content-types="xml">
    <p:documentation>
      Supplementary XML documents passed alongside the primary input to the
      xml2tex XSLT mode (accessible via collection()).
    </p:documentation>
    <p:empty/>
  </p:input>

  <p:output port="result" primary="true" content-types="text/plain"
    serialization="map { 'method': 'text', 'media-type': 'text/plain', 'encoding': 'utf-8' }">
    <p:documentation>Provides the serialized TeX document as UTF-8 plain text.</p:documentation>
    <p:pipe step="serialize-tex" port="result"/>
  </p:output>

  <p:output port="xml-with-normalized-equations" primary="false" content-types="xml">
    <p:documentation>Provides the XML document with normalized MathML equations.</p:documentation>
    <p:pipe step="choose-to-run-mml2tex" port="xml-with-normalized-equations"/>
  </p:output>

  <p:output port="generated-xsl" primary="false" content-types="xml">
    <p:documentation>Provides the XSLT stylesheet generated from the merged configuration.</p:documentation>
    <p:pipe step="debug-conf" port="result"/>
  </p:output>

  <p:output port="report" primary="false" sequence="true" content-types="xml">
    <p:documentation>Collects schema validation warnings and recovered error reports.</p:documentation>
    <p:pipe step="load-config" port="report"/>
    <p:pipe step="try-validate" port="report"/>
    <p:pipe step="html2cals-tables" port="report"/>
    <p:pipe step="choose-to-run-mml2tex" port="report"/>
    <p:pipe step="escape-bad-chars" port="report"/>
    <p:pipe step="xml2tex-mode" port="report"/>
    <p:pipe step="clean" port="report"/>
  </p:output>

  <p:option name="debug" as="xs:string" select="'no'"/>
  <p:option name="debug-dir-uri" as="xs:string" select="'debug'"/>
  <p:option name="status-dir-uri" as="xs:string" select="''"/>
  <p:option name="fail-on-error" as="xs:string" select="'yes'"/>
  <p:option name="preprocessing" as="xs:string" select="'yes'"/>
  <p:option name="table-model" as="xs:string" select="''"/>
  <p:option name="table-grid" as="xs:string" select="''"/>
  <p:option name="no-table-grid-att" as="xs:string" select="'role'"/>
  <p:option name="no-table-grid-style" as="xs:string" select="'blind-table'"/>
  <p:option name="nested-tables" as="xs:string" select="'yes'"/>
  <p:option name="prefix" as="xs:string" select="'xml2tex/'"/>
  <p:option name="texmap-uri" as="xs:string" select="'../texmap/texmap.xml'"/>
  <p:option name="texmap-upgreek-uri" as="xs:string" select="'../texmap/texmap-upgreek.xml'"/>
  <p:option name="only-tex-body" as="xs:string" select="'no'"/>
  <p:option name="set-math-style" as="xs:string" select="'no'"/>
  <p:option name="always-use-left-right" as="xs:string" select="'no'"/>
  <p:option name="collect-all-xsl" as="xs:string" select="'no'"/>
  <p:option name="xslt-version" as="xs:string" select="'2.0'"/>
  <p:option name="store-additional-outputs" as="xs:string" select="'yes'"/>
  <p:option name="parameters" as="map(xs:QName, item()*)" select="map {}">
    <p:documentation>
      Additional XProc 3.0 QName parameter map merged over the paths param-set.
    </p:documentation>
  </p:option>

  <p:variable name="all-params" as="map(xs:QName, item()*)" select="
    map:merge((
      for $p in /c:param-set/c:param[normalize-space(@name)]
      return map:entry(
        if (normalize-space($p/@namespace))
        then QName(string($p/@namespace), string($p/@name))
        else if (contains($p/@name, ':'))
        then resolve-QName(string($p/@name), $p)
        else QName('', string($p/@name)),
        xs:untypedAtomic(string($p/@value))
      ),
      $parameters
    ), map { 'duplicates': 'use-last' })
  ">
    <p:pipe step="xml2tex" port="paths"/>
  </p:variable>

  <p:variable name="collect-all-xsl-var" as="xs:string"
    select="(string($all-params(QName('', 'collect-all-xsl')))[normalize-space()], $collect-all-xsl)[1]"/>

  <!-- Store effective parameters and options when debug is enabled -->
  <p:choose name="store-params-debug">
    <p:when test="$debug = ('yes', 'true')">
      <p:identity name="params-debug-doc">
        <p:with-input>
          <p:inline>
            <c:param-set>
              <c:param name="debug" value="{$debug}"/>
              <c:param name="debug-dir-uri" value="{$debug-dir-uri}"/>
              <c:param name="status-dir-uri" value="{$status-dir-uri}"/>
              <c:param name="fail-on-error" value="{$fail-on-error}"/>
              <c:param name="preprocessing" value="{$preprocessing}"/>
              <c:param name="table-model" value="{$table-model}"/>
              <c:param name="table-grid" value="{$table-grid}"/>
              <c:param name="no-table-grid-att" value="{$no-table-grid-att}"/>
              <c:param name="no-table-grid-style" value="{$no-table-grid-style}"/>
              <c:param name="nested-tables" value="{$nested-tables}"/>
              <c:param name="prefix" value="{$prefix}"/>
              <c:param name="texmap-uri" value="{$texmap-uri}"/>
              <c:param name="texmap-upgreek-uri" value="{$texmap-upgreek-uri}"/>
              <c:param name="only-tex-body" value="{$only-tex-body}"/>
              <c:param name="set-math-style" value="{$set-math-style}"/>
              <c:param name="always-use-left-right" value="{$always-use-left-right}"/>
              <c:param name="collect-all-xsl" value="{$collect-all-xsl-var}"/>
              <c:param name="xslt-version" value="{$xslt-version}"/>
            </c:param-set>
          </p:inline>
        </p:with-input>
      </p:identity>
      <p:insert match="/c:param-set" position="first-child">
        <p:with-input port="source">
          <p:pipe step="params-debug-doc" port="result"/>
        </p:with-input>
        <p:with-input port="insertion" select="/c:param-set/*">
          <p:pipe step="xml2tex" port="paths"/>
        </p:with-input>
      </p:insert>
      <xml2tex:store-debug pipeline-step="{$prefix}00.params-and-vars"
        active="{$debug}" base-uri="{$debug-dir-uri}"/>
      <p:sink/>
    </p:when>
    <p:otherwise>
      <p:sink>
        <p:with-input><p:empty/></p:with-input>
      </p:sink>
    </p:otherwise>
  </p:choose>

  <!-- Load configuration recursively -->
  <xml2tex:load-config name="load-config"
    fail-on-error="{$fail-on-error}"
    collect-all-xsl="{$collect-all-xsl-var}">
    <p:with-input port="source">
      <p:pipe step="xml2tex" port="conf"/>
    </p:with-input>
  </xml2tex:load-config>

  <xml2tex:store-debug name="store-config"
    pipeline-step="{$prefix}04.loaded-config"
    active="{$debug}" base-uri="{$debug-dir-uri}"/>

  <!-- Validate merged configuration with RelaxNG schema (warn on mismatch, continue).
       Strip synthetic xml:base attributes added by load-config on template/regex elements
       only for schema validation while keeping them intact for conf2xsl source PIs. -->
  <p:delete name="config-for-validation" match="xml2tex:template/@xml:base | xml2tex:regex/@xml:base">
    <p:with-input port="source">
      <p:pipe step="store-config" port="result"/>
    </p:with-input>
  </p:delete>

  <p:try name="try-validate">
    <p:output port="result" primary="true">
      <p:pipe step="validate" port="result"/>
    </p:output>
    <p:output port="report" primary="false" sequence="true">
      <p:empty/>
    </p:output>

    <p:validate-with-relax-ng name="validate" assert-valid="true">
      <p:with-input port="source">
        <p:pipe step="config-for-validation" port="result"/>
      </p:with-input>
      <p:with-input port="schema">
        <p:document href="../schema/xml2tex.rng"/>
      </p:with-input>
    </p:validate-with-relax-ng>

    <p:catch name="catch-validate">
      <p:output port="result" primary="true">
        <p:pipe step="warn-invalid" port="result"/>
      </p:output>
      <p:output port="report" primary="false" sequence="true">
        <p:pipe step="catch-validate" port="error"/>
      </p:output>

      <p:identity name="warn-invalid"
        message="[WARNING]: Configuration is not valid with respect to the schema. Please validate your configuration file with schema/xml2tex.rng.">
        <p:with-input>
          <p:pipe step="store-config" port="result"/>
        </p:with-input>
      </p:identity>
    </p:catch>
  </p:try>

  <xml2tex:progress-msg name="msg-1"
    file="xml2tex-validate-config.txt"
    message="Validation of xml2tex configuration successful"
    status-dir-uri="{$status-dir-uri}"/>

  <p:sink/>

  <!-- Load generator XSLT through cascade -->
  <p:variable name="generator-fallback" as="xs:string"
    select="if (doc-available('http://transpect.io/xml2tex/xsl/xml2tex.xsl'))
            then 'http://transpect.io/xml2tex/xsl/xml2tex.xsl'
            else string(resolve-uri('../xsl/xml2tex.xsl'))"/>

  <xml2tex:load-cascaded name="load-generate-conf-xsl"
    filename="xml2tex/xml2tex.xsl"
    fallback="{$generator-fallback}"
    debug="{$debug}" debug-dir-uri="{$debug-dir-uri}">
    <p:with-input port="paths">
      <p:pipe step="xml2tex" port="paths"/>
    </p:with-input>
    <p:with-option name="parameters" select="$all-params"/>
  </xml2tex:load-cascaded>

  <!-- Generate XSLT stylesheet from merged configuration -->
  <p:xslt name="conf2xsl">
    <p:with-input port="source">
      <p:pipe step="store-config" port="result"/>
    </p:with-input>
    <p:with-input port="stylesheet">
      <p:pipe step="load-generate-conf-xsl" port="result"/>
    </p:with-input>
    <p:with-option name="parameters" select="
      map:merge((
        $all-params,
        map {
          QName('', 'debug'): $debug,
          QName('', 'debug-dir-uri'): $debug-dir-uri,
          QName('', 'xslt-version'): $xslt-version,
          QName('', 'table-model'): $table-model,
          QName('', 'only-tex-body'): $only-tex-body
        }
      ), map { 'duplicates': 'use-last' })
    "/>
  </p:xslt>

  <xml2tex:store-debug name="debug-conf" extension="xsl"
    pipeline-step="{$prefix}08.config"
    active="{$debug}" base-uri="{$debug-dir-uri}"/>

  <xml2tex:progress-msg name="msg-2"
    file="xml2tex-convert-tables.txt"
    message="Convert CALS tables to TeX tabular"
    status-dir-uri="{$status-dir-uri}"/>

  <p:sink/>

  <!-- Resolve effective table options from step options and merged config -->
  <p:variable name="effective-table-model" as="xs:string"
    select="($table-model[normalize-space()], string(/xml2tex:set/@table-model)[normalize-space()], 'tabularx')[1]">
    <p:pipe step="store-config" port="result"/>
  </p:variable>

  <p:variable name="effective-table-grid" as="xs:string"
    select="($table-grid[normalize-space()], string(/xml2tex:set/@table-grid)[normalize-space()], 'yes')[1]">
    <p:pipe step="store-config" port="result"/>
  </p:variable>

  <p:variable name="table-params" as="map(xs:QName, item()*)" select="
    map:merge((
      $all-params,
      map {
        QName('', 'table-model'): $effective-table-model,
        QName('', 'table-grid'): $effective-table-grid,
        QName('', 'table-col-declaration'): string(/xml2tex:set/@table-col-declaration),
        QName('', 'table-first-col-declaration'): string(/xml2tex:set/@table-first-col-declaration),
        QName('', 'table-last-col-declaration'): string(/xml2tex:set/@table-last-col-declaration),
        QName('', 'table-multirow-width'): (string(/xml2tex:set/@table-multirow-width)[normalize-space()], '*')[1],
        QName('', 'table-subhead-cell-style-regex'): (string(/xml2tex:set/@table-subhead-cell-style-regex)[normalize-space()], 'xerif-subhead-cell-style')[1],
        QName('', 'no-table-grid-att'): $no-table-grid-att,
        QName('', 'no-table-grid-style'): $no-table-grid-style,
        QName('', 'debug'): $debug,
        QName('', 'debug-dir-uri'): $debug-dir-uri
      },
      if (/xml2tex:set/@table-col-separator) then map { QName('', 'table-col-separator'): string(/xml2tex:set/@table-col-separator) } else map {},
      if (/xml2tex:set/@table-first-col-separator) then map { QName('', 'table-first-col-separator'): string(/xml2tex:set/@table-first-col-separator) } else map {},
      if (/xml2tex:set/@table-last-col-separator) then map { QName('', 'table-last-col-separator'): string(/xml2tex:set/@table-last-col-separator) } else map {}
    ), map { 'duplicates': 'use-last' })
  ">
    <p:pipe step="store-config" port="result"/>
  </p:variable>

  <!-- Optional HTML-to-CALS table conversion -->
  <p:count name="html2cals-override-count">
    <p:with-input port="source">
      <p:pipe step="xml2tex" port="html2calstable-xslt"/>
    </p:with-input>
  </p:count>

  <p:variable name="has-html2cals-override" as="xs:boolean" select="xs:integer(/c:result) gt 0">
    <p:pipe step="html2cals-override-count" port="result"/>
  </p:variable>

  <p:choose name="html2cals-tables">
    <p:with-input>
      <p:pipe step="xml2tex" port="source"/>
    </p:with-input>
    <p:when test="exists(//*:table//*:td)">
      <p:output port="result" primary="true">
        <p:pipe step="html2cals" port="result"/>
      </p:output>
      <p:output port="report" primary="false" sequence="true">
        <p:pipe step="html2cals" port="report"/>
      </p:output>

      <p:choose name="select-html2cals-xsl">
        <p:when test="$has-html2cals-override">
          <p:output port="result" primary="true"/>
          <p:identity>
            <p:with-input>
              <p:pipe step="xml2tex" port="html2calstable-xslt"/>
            </p:with-input>
          </p:identity>
        </p:when>
        <p:otherwise>
          <p:output port="result" primary="true"/>
          <p:variable name="html2cals-fallback" as="xs:string"
            select="if (doc-available('http://this.transpect.io/xslt-util/calstable/xsl/html2calstable.xsl'))
                    then 'http://this.transpect.io/xslt-util/calstable/xsl/html2calstable.xsl'
                    else 'http://transpect.io/xslt-util/calstable/xsl/html2calstable.xsl'"/>
          <xml2tex:load-cascaded filename="xslt-util/calstable/xsl/html2calstable.xsl"
            fallback="{$html2cals-fallback}"
            debug="{$debug}" debug-dir-uri="{$debug-dir-uri}">
            <p:with-input port="paths">
              <p:pipe step="xml2tex" port="paths"/>
            </p:with-input>
            <p:with-option name="parameters" select="$all-params"/>
          </xml2tex:load-cascaded>
        </p:otherwise>
      </p:choose>

      <xml2tex:xslt-mode name="html2cals" prefix="{$prefix}10"
        debug="{$debug}" debug-dir-uri="{$debug-dir-uri}" status-dir-uri="{$status-dir-uri}"
        fail-on-error="{$fail-on-error}">
        <p:with-input port="source">
          <p:pipe step="xml2tex" port="source"/>
        </p:with-input>
        <p:with-input port="stylesheet">
          <p:pipe step="select-html2cals-xsl" port="result"/>
        </p:with-input>
        <p:with-input port="paths">
          <p:pipe step="xml2tex" port="paths"/>
        </p:with-input>
        <p:with-option name="mode" select="QName('', 'html2cals')"/>
        <p:with-option name="parameters" select="map:merge(($all-params, map { QName('', 'process-tables-only'): 'yes' }), map { 'duplicates': 'use-last' })"/>
      </xml2tex:xslt-mode>
    </p:when>
    <p:otherwise>
      <p:output port="result" primary="true"/>
      <p:output port="report" primary="false" sequence="true">
        <p:empty/>
      </p:output>
      <p:identity>
        <p:with-input>
          <p:pipe step="xml2tex" port="source"/>
        </p:with-input>
      </p:identity>
    </p:otherwise>
  </p:choose>

  <!-- Normalize CALS tables or resolve nested tables unless htmltabs is active -->
  <p:choose name="resolve-tables-or-normalize">
    <p:with-input>
      <p:pipe step="html2cals-tables" port="result"/>
    </p:with-input>
    <p:when test="$effective-table-model eq 'htmltabs'">
      <p:output port="result" primary="true"/>
      <p:identity/>
    </p:when>
    <p:when test="$nested-tables eq 'yes'">
      <p:output port="result" primary="true"/>
      <xml2tex:normalize-calstables name="normalize-calstables"/>
    </p:when>
    <p:otherwise>
      <p:output port="result" primary="true"/>
      <xml2tex:resolve-nested-calstables name="resolve-calstables"/>
    </p:otherwise>
  </p:choose>

  <xml2tex:store-debug name="debug-calstables"
    pipeline-step="{$prefix}14.normalize-calstables"
    active="{$debug}" base-uri="{$debug-dir-uri}"/>

  <!-- Convert CALS tables to htmltabs or tabular/tabularx processing instructions -->
  <p:choose name="only-run-if-tables-present">
    <p:with-input>
      <p:pipe step="debug-calstables" port="result"/>
    </p:with-input>
    <p:when test="exists(//dbk:entry | //entry)">
      <p:output port="result" primary="true">
        <p:pipe step="debug-cals2tex" port="result"/>
      </p:output>

      <p:choose name="choose-table-model-xslt">
        <p:when test="$effective-table-model eq 'htmltabs'">
          <p:output port="result" primary="true"/>
          <p:variable name="htmltabs-fallback" as="xs:string"
            select="if (doc-available('http://transpect.io/xml2tex/xsl/calstable2htmltabs.xsl'))
                    then 'http://transpect.io/xml2tex/xsl/calstable2htmltabs.xsl'
                    else string(resolve-uri('../xsl/calstable2htmltabs.xsl'))"/>
          <xml2tex:load-cascaded filename="xml2tex/calstable2htmltabs.xsl"
            fallback="{$htmltabs-fallback}"
            debug="{$debug}" debug-dir-uri="{$debug-dir-uri}">
            <p:with-input port="paths">
              <p:pipe step="xml2tex" port="paths"/>
            </p:with-input>
            <p:with-option name="parameters" select="$all-params"/>
          </xml2tex:load-cascaded>
        </p:when>
        <p:otherwise>
          <p:output port="result" primary="true"/>
          <p:variable name="tabular-fallback" as="xs:string"
            select="if (doc-available('http://transpect.io/xml2tex/xsl/calstable2tabular.xsl'))
                    then 'http://transpect.io/xml2tex/xsl/calstable2tabular.xsl'
                    else string(resolve-uri('../xsl/calstable2tabular.xsl'))"/>
          <xml2tex:load-cascaded filename="xml2tex/calstable2tabular.xsl"
            fallback="{$tabular-fallback}"
            debug="{$debug}" debug-dir-uri="{$debug-dir-uri}">
            <p:with-input port="paths">
              <p:pipe step="xml2tex" port="paths"/>
            </p:with-input>
            <p:with-option name="parameters" select="$all-params"/>
          </xml2tex:load-cascaded>
        </p:otherwise>
      </p:choose>

      <p:xslt name="cals2tabular" template-name="main">
        <p:with-input port="source">
          <p:pipe step="debug-calstables" port="result"/>
        </p:with-input>
        <p:with-input port="stylesheet">
          <p:pipe step="choose-table-model-xslt" port="result"/>
        </p:with-input>
        <p:with-option name="parameters" select="$table-params"/>
      </p:xslt>

      <xml2tex:store-debug name="debug-cals2tex"
        pipeline-step="{$prefix}18.cals2tex"
        active="{$debug}" base-uri="{$debug-dir-uri}">
        <p:with-input port="source">
          <p:pipe step="cals2tabular" port="result"/>
        </p:with-input>
      </xml2tex:store-debug>
    </p:when>
    <p:otherwise>
      <p:output port="result" primary="true"/>
      <p:identity/>
    </p:otherwise>
  </p:choose>

  <!-- Convert MathML equations to mml2tex processing instructions -->
  <p:choose name="choose-to-run-mml2tex">
    <p:with-input>
      <p:pipe step="only-run-if-tables-present" port="result"/>
    </p:with-input>
    <p:when test="exists(//mml:math)">
      <p:output port="result" primary="true">
        <p:pipe step="debug-mml2tex" port="result"/>
      </p:output>
      <p:output port="xml-with-normalized-equations" primary="false">
        <p:pipe step="mml2tex" port="xml-with-normalized-equations"/>
      </p:output>
      <p:output port="report" primary="false" sequence="true">
        <p:pipe step="mml2tex" port="report"/>
      </p:output>

      <xml2tex:progress-msg name="msg-3"
        file="xml2tex-convert-mml.txt"
        message="Convert MathML equations to TeX"
        status-dir-uri="{$status-dir-uri}"/>

      <xml2tex:mml2tex name="mml2tex"
        preprocessing="{$preprocessing}"
        set-math-style="{$set-math-style}"
        always-use-left-right="{$always-use-left-right}"
        texmap-uri="{$texmap-uri}"
        texmap-upgreek-uri="{$texmap-upgreek-uri}"
        fail-on-error="{$fail-on-error}"
        debug="{$debug}" debug-dir-uri="{$debug-dir-uri}"
        status-dir-uri="{$status-dir-uri}">
        <p:with-input port="paths">
          <p:pipe step="xml2tex" port="paths"/>
        </p:with-input>
        <p:with-option name="parameters" select="$all-params"/>
      </xml2tex:mml2tex>

      <xml2tex:store-debug name="debug-mml2tex"
        pipeline-step="{$prefix}20.mml2tex"
        active="{$debug}" base-uri="{$debug-dir-uri}"/>
    </p:when>
    <p:otherwise>
      <p:output port="result" primary="true">
        <p:pipe step="no-mml2tex-conversion" port="result"/>
      </p:output>
      <p:output port="xml-with-normalized-equations" primary="false">
        <p:pipe step="no-mml2tex-conversion" port="result"/>
      </p:output>
      <p:output port="report" primary="false" sequence="true">
        <p:empty/>
      </p:output>
      <p:identity name="no-mml2tex-conversion"/>
    </p:otherwise>
  </p:choose>

  <xml2tex:progress-msg name="msg-4"
    file="xml2tex-convert-xml.txt"
    message="Apply xml2tex configuration and convert XML to LaTeX"
    status-dir-uri="{$status-dir-uri}"/>

  <!-- Keep generated-xsl unmodified, but strip xsl:output method=text for intermediate XML modes -->
  <p:delete name="conf-xsl-for-modes" match="/xsl:stylesheet/xsl:output">
    <p:with-input port="source">
      <p:pipe step="debug-conf" port="result"/>
    </p:with-input>
  </p:delete>

  <!-- Apply generated stylesheet in three modes: escape-bad-chars, xml2tex, clean -->
  <xml2tex:xslt-mode name="escape-bad-chars" prefix="{$prefix}30"
    debug="{$debug}" debug-dir-uri="{$debug-dir-uri}" status-dir-uri="{$status-dir-uri}"
    fail-on-error="{$fail-on-error}">
    <p:with-input port="source">
      <p:pipe step="msg-4" port="result"/>
    </p:with-input>
    <p:with-input port="stylesheet">
      <p:pipe step="conf-xsl-for-modes" port="result"/>
    </p:with-input>
    <p:with-input port="paths">
      <p:pipe step="xml2tex" port="paths"/>
    </p:with-input>
    <p:with-option name="mode" select="QName('', 'escape-bad-chars')"/>
    <p:with-option name="parameters" select="$all-params"/>
  </xml2tex:xslt-mode>

  <xml2tex:xslt-mode name="xml2tex-mode" prefix="{$prefix}33"
    debug="{$debug}" debug-dir-uri="{$debug-dir-uri}" status-dir-uri="{$status-dir-uri}"
    fail-on-error="{$fail-on-error}">
    <p:with-input port="source">
      <p:pipe step="escape-bad-chars" port="result"/>
      <p:pipe step="xml2tex" port="additional-source"/>
    </p:with-input>
    <p:with-input port="stylesheet">
      <p:pipe step="conf-xsl-for-modes" port="result"/>
    </p:with-input>
    <p:with-input port="paths">
      <p:pipe step="xml2tex" port="paths"/>
    </p:with-input>
    <p:with-option name="mode" select="QName('', 'xml2tex')"/>
    <p:with-option name="parameters" select="$all-params"/>
  </xml2tex:xslt-mode>

  <xml2tex:xslt-mode name="clean" prefix="{$prefix}36"
    debug="{$debug}" debug-dir-uri="{$debug-dir-uri}" status-dir-uri="{$status-dir-uri}"
    fail-on-error="{$fail-on-error}">
    <p:with-input port="source">
      <p:pipe step="xml2tex-mode" port="result"/>
    </p:with-input>
    <p:with-input port="stylesheet">
      <p:pipe step="conf-xsl-for-modes" port="result"/>
    </p:with-input>
    <p:with-input port="paths">
      <p:pipe step="xml2tex" port="paths"/>
    </p:with-input>
    <p:with-option name="mode" select="QName('', 'clean')"/>
    <p:with-option name="parameters" select="$all-params"/>
  </xml2tex:xslt-mode>

  <!-- Store nested xml2tex:file outputs (c:data inside /c:data) and strip them from primary output -->
  <p:choose name="handle-additional-outputs">
    <p:with-input>
      <p:pipe step="clean" port="result"/>
    </p:with-input>
    <p:when test="$store-additional-outputs = ('yes', 'true') and exists(/c:data//c:data[@href])">
      <p:output port="result" primary="true"/>
      <p:viewport name="store-additional-outputs" match="/c:data//c:data[@href]">
        <p:variable name="file-href" as="xs:string" select="string(/c:data/@href)"/>
        <p:variable name="file-method" as="xs:string" select="(string(/c:data/@method)[normalize-space()], 'text')[1]"/>
        <p:variable name="file-encoding" as="xs:string" select="(string(/c:data/@encoding)[normalize-space()], 'utf-8')[1]"/>

        <p:choose>
          <p:when test="$file-method = ('xml', 'html', 'xhtml')">
            <p:unwrap match="c:data"/>
            <p:store href="{$file-href}">
              <p:with-option name="serialization"
                select="map { 'method': $file-method, 'encoding': $file-encoding }"/>
            </p:store>
            <p:sink/>
          </p:when>
          <p:otherwise>
            <p:store href="{$file-href}">
              <p:with-option name="serialization"
                select="map { 'method': 'text', 'encoding': $file-encoding }"/>
            </p:store>
            <p:sink/>
          </p:otherwise>
        </p:choose>

        <p:identity>
          <p:with-input><p:empty/></p:with-input>
        </p:identity>
      </p:viewport>
    </p:when>
    <p:otherwise>
      <p:output port="result" primary="true"/>
      <p:identity/>
    </p:otherwise>
  </p:choose>

  <!-- Serialize primary c:data result to UTF-8 text/plain -->
  <p:xslt name="serialize-tex">
    <p:with-input port="source">
      <p:pipe step="handle-additional-outputs" port="result"/>
    </p:with-input>
    <p:with-input port="stylesheet">
      <p:inline expand-text="false">
        <xsl:stylesheet xmlns:xsl="http://www.w3.org/1999/XSL/Transform" version="2.0">
          <xsl:output method="text" media-type="text/plain" encoding="UTF-8"/>
          <xsl:template match="/">
            <xsl:value-of select="."/>
          </xsl:template>
        </xsl:stylesheet>
      </p:inline>
    </p:with-input>
  </p:xslt>

</p:declare-step>
