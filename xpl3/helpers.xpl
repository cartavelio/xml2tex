<?xml version="1.0" encoding="UTF-8"?>
<p:library xmlns:p="http://www.w3.org/ns/xproc"
  xmlns:c="http://www.w3.org/ns/xproc-step"
  xmlns:xs="http://www.w3.org/2001/XMLSchema"
  xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
  xmlns:map="http://www.w3.org/2005/xpath-functions/map"
  xmlns:dbk="http://docbook.org/ns/docbook"
  xmlns:mml="http://www.w3.org/1998/Math/MathML"
  xmlns:calstable="http://docs.oasis-open.org/ns/oasis-exchange/table"
  xmlns:xml2tex="http://transpect.io/xml2tex"
  xmlns:tr="http://transpect.io"
  version="3.0">

  <p:documentation>
    XProc 3.0 orchestration helpers for xml2tex. Replaces legacy XProc 1.0
    transpect utility steps while reusing maintained XSLT transforms.
  </p:documentation>

  <p:declare-step type="xml2tex:store-debug" name="store-debug">
    <p:input port="source" primary="true" sequence="true"/>
    <p:output port="result" primary="true" sequence="true">
      <p:pipe step="store-debug" port="source"/>
    </p:output>

    <p:option name="pipeline-step" as="xs:string" required="true"/>
    <p:option name="extension" as="xs:string" select="''"/>
    <p:option name="active" as="xs:string" select="'no'"/>
    <p:option name="base-uri" as="xs:string" select="'debug'"/>
    <p:option name="indent" as="xs:boolean" select="true()"/>

    <p:variable name="enabled" as="xs:boolean"
      select="$active = ('yes', 'true')
              and normalize-space($base-uri) ne ''
              and not(matches($base-uri, '[?&amp;]enabled=false(&amp;|$)'))"/>

    <p:choose name="maybe-store">
      <p:when test="$enabled">
        <p:output port="result" primary="true" sequence="true">
          <p:pipe step="store-debug" port="source"/>
        </p:output>
        <p:variable name="clean-base" as="xs:string"
          select="replace(replace($base-uri, '\?.*$', ''), '/+$', '')"/>
        <p:variable name="step-path" as="xs:string"
          select="replace($pipeline-step, '^/+', '')"/>
        <p:variable name="ext" as="xs:string"
          select="if (normalize-space($extension) ne '') then $extension else 'xml'"/>
        <p:variable name="target-base" as="xs:anyURI"
          select="resolve-uri(concat($clean-base, '/', $step-path))"/>

        <p:count name="doc-count">
          <p:with-input port="source">
            <p:pipe step="store-debug" port="source"/>
          </p:with-input>
        </p:count>
        <p:variable name="count" as="xs:integer" select="xs:integer(/c:result)">
          <p:pipe step="doc-count" port="result"/>
        </p:variable>

        <p:choose>
          <p:when test="$count eq 1">
            <p:store href="{$target-base}.{$ext}">
              <p:with-input port="source">
                <p:pipe step="store-debug" port="source"/>
              </p:with-input>
              <p:with-option name="serialization"
                select="map { 'method': if ($ext = ('txt', 'tex')) then 'text' else 'xml', 'indent': $indent, 'encoding': 'utf-8' }"/>
            </p:store>
            <p:sink/>
          </p:when>
          <p:when test="$count gt 1">
            <p:for-each>
              <p:with-input>
                <p:pipe step="store-debug" port="source"/>
              </p:with-input>
              <p:store href="{$target-base}/{p:iteration-position()}.{$ext}">
                <p:with-option name="serialization"
                  select="map { 'method': if ($ext = ('txt', 'tex')) then 'text' else 'xml', 'indent': $indent, 'encoding': 'utf-8' }"/>
              </p:store>
              <p:sink/>
            </p:for-each>
          </p:when>
          <p:otherwise>
            <p:sink>
              <p:with-input><p:empty/></p:with-input>
            </p:sink>
          </p:otherwise>
        </p:choose>
      </p:when>
      <p:otherwise>
        <p:output port="result" primary="true" sequence="true"/>
        <p:identity>
          <p:with-input>
            <p:pipe step="store-debug" port="source"/>
          </p:with-input>
        </p:identity>
      </p:otherwise>
    </p:choose>
  </p:declare-step>

  <p:declare-step type="xml2tex:progress-msg" name="progress-msg">
    <p:input port="source" primary="true" sequence="true"/>
    <p:output port="result" primary="true" sequence="true">
      <p:pipe step="progress-msg" port="source"/>
    </p:output>

    <p:option name="file" as="xs:string" required="true"/>
    <p:option name="message" as="xs:string" required="true"/>
    <p:option name="status-dir-uri" as="xs:string" select="''"/>

    <p:variable name="enabled" as="xs:boolean"
      select="normalize-space($status-dir-uri) ne ''
              and not(matches($status-dir-uri, '[?&amp;]enabled=false(&amp;|$)'))"/>

    <p:choose name="maybe-progress">
      <p:when test="$enabled">
        <p:output port="result" primary="true" sequence="true">
          <p:pipe step="progress-msg" port="source"/>
        </p:output>
        <p:variable name="clean-dir" as="xs:string"
          select="concat(replace(replace($status-dir-uri, '\?.*$', ''), '/+$', ''), '/')"/>
        <p:variable name="target-uri" as="xs:anyURI"
          select="resolve-uri($file, resolve-uri($clean-dir))"/>

        <p:identity>
          <p:with-input>
            <p:inline content-type="text/plain">{$message}&#xa;</p:inline>
          </p:with-input>
        </p:identity>
        <p:store href="{$target-uri}">
          <p:with-option name="serialization" select="map { 'method': 'text', 'encoding': 'utf-8' }"/>
        </p:store>
        <p:sink/>
      </p:when>
      <p:otherwise>
        <p:output port="result" primary="true" sequence="true"/>
        <p:identity>
          <p:with-input>
            <p:pipe step="progress-msg" port="source"/>
          </p:with-input>
        </p:identity>
      </p:otherwise>
    </p:choose>
  </p:declare-step>

  <p:declare-step type="xml2tex:load-cascaded" name="load-cascaded">
    <p:documentation>
      Loads the most specific XML resource matching $filename from the cascade
      paths (s9y1-path..s9y9-path in descending specificity), supporting localized
      variants and dynamic .xsl generators, with catalog-resolved $fallback.
    </p:documentation>

    <p:input port="paths" primary="false" content-types="xml">
      <p:inline><c:param-set/></p:inline>
    </p:input>
    <p:output port="result" primary="true" sequence="true" content-types="xml"/>

    <p:option name="filename" as="xs:string" required="true"/>
    <p:option name="fallback" as="xs:string" select="''"/>
    <p:option name="required" as="xs:string" select="'yes'"/>
    <p:option name="set-xml-base-attribute" as="xs:string" select="'yes'"/>
    <p:option name="debug" as="xs:string" select="'no'"/>
    <p:option name="debug-dir-uri" as="xs:string" select="'debug'"/>
    <p:option name="parameters" as="map(xs:QName, item()*)" select="map {}"/>

    <p:variable name="merged-params" as="map(xs:QName, item()*)" select="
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
      <p:pipe step="load-cascaded" port="paths"/>
    </p:variable>

    <p:variable name="cascade-paths" as="xs:string*"
      select="for $i in 1 to 9
              return let $v := string($merged-params(QName('', concat('s9y', $i, '-path'))))
              return if (normalize-space($v) ne '')
                     then concat(replace($v, '/+$', ''), '/')
                     else ()"/>

    <p:variable name="interface-lang" as="xs:string"
      select="let $v := string($merged-params(QName('', 'interface-language')))
              return if (normalize-space($v) ne '') then replace($v, '^([a-zA-Z]+).*$', '$1') else 'en'"/>

    <p:variable name="candidates" as="xs:string*"
      select="(
        for $base in $cascade-paths
        return let $full := string(resolve-uri($filename, $base)),
                   $l10n := if (matches($full, '\.[^./]+$'))
                            then replace($full, '(\.[^./]+)$', concat('.', $interface-lang, '$1'))
                            else ''
               return ($l10n[normalize-space()], $full, concat($full, '.xsl')),
        $fallback[normalize-space()]
      )"/>

    <p:variable name="selected-uri" as="xs:string?"
      select="($candidates[doc-available(.)])[1]"/>

    <p:choose>
      <p:when test="exists($selected-uri)">
        <p:output port="result" primary="true" sequence="true"/>

        <p:load name="loaded" href="{$selected-uri}"/>

        <p:variable name="leaf-name" as="xs:string" select="replace($filename, '^.+/', '')"/>
        <p:variable name="is-dynamic-xsl" as="xs:boolean"
          select="$selected-uri ne $fallback
                  and ends-with($selected-uri, concat($leaf-name, '.xsl'))"/>

        <p:choose name="maybe-eval-xsl">
          <p:when test="$is-dynamic-xsl">
            <p:output port="result" primary="true"/>
            <p:variable name="generated-base" as="xs:anyURI"
              select="xs:anyURI(replace($selected-uri, '\.xsl$', ''))"/>
            <p:xslt template-name="main">
              <p:with-input port="source"><p:empty/></p:with-input>
              <p:with-input port="stylesheet">
                <p:pipe step="loaded" port="result"/>
              </p:with-input>
              <p:with-option name="parameters" select="$merged-params"/>
            </p:xslt>
            <p:set-properties>
              <p:with-option name="properties" select="map { 'base-uri': $generated-base }"/>
            </p:set-properties>
          </p:when>
          <p:otherwise>
            <p:output port="result" primary="true"/>
            <p:identity>
              <p:with-input>
                <p:pipe step="loaded" port="result"/>
              </p:with-input>
            </p:identity>
          </p:otherwise>
        </p:choose>

        <p:choose name="maybe-add-base">
          <p:when test="$set-xml-base-attribute = ('yes', 'true')">
            <p:output port="result" primary="true"/>
            <p:add-attribute match="/*" attribute-name="xml:base"
              attribute-value="{(string(base-uri(/*))[normalize-space()], $selected-uri)[1]}"/>
          </p:when>
          <p:otherwise>
            <p:output port="result" primary="true"/>
            <p:identity/>
          </p:otherwise>
        </p:choose>

        <xml2tex:store-debug active="{$debug}" base-uri="{$debug-dir-uri}"
          pipeline-step="{replace($filename, '^(.+?)\.([^/]+)$', '$1')}"
          extension="{if (matches($filename, '\.[^./]+$')) then replace($filename, '^.+?\.([^./]+)$', '$1') else 'xml'}"/>
      </p:when>
      <p:when test="$required = ('yes', 'true')">
        <p:output port="result" primary="true" sequence="true"/>
        <p:error code="xml2tex:load-cascaded-not-found">
          <p:with-input>
            <p:inline>
              <c:errors>
                <c:error code="xml2tex:load-cascaded-not-found">load-cascaded: no file available for {$filename} (fallback: {$fallback})</c:error>
              </c:errors>
            </p:inline>
          </p:with-input>
        </p:error>
      </p:when>
      <p:otherwise>
        <p:output port="result" primary="true" sequence="true"/>
        <p:identity>
          <p:with-input><p:empty/></p:with-input>
        </p:identity>
      </p:otherwise>
    </p:choose>
  </p:declare-step>

  <p:declare-step type="xml2tex:xslt-mode" name="xslt-mode">
    <p:documentation>
      Runs an XSLT transformation in a specified QName mode with parameter map
      and paths param-set merging, optional secondary output storage, debug
      dumps, and configurable fail-on-error reporting.
    </p:documentation>

    <p:input port="source" primary="true" sequence="true"/>
    <p:input port="stylesheet" primary="false"/>
    <p:input port="paths" primary="false">
      <p:inline><c:param-set/></p:inline>
    </p:input>

    <p:output port="result" primary="true" sequence="true">
      <p:pipe step="try-xslt" port="result"/>
    </p:output>
    <p:output port="secondary" primary="false" sequence="true">
      <p:pipe step="try-xslt" port="secondary"/>
    </p:output>
    <p:output port="report" primary="false" sequence="true">
      <p:pipe step="try-xslt" port="report"/>
    </p:output>

    <p:option name="mode" as="xs:QName" required="true"/>
    <p:option name="parameters" as="map(xs:QName, item()*)" select="map {}"/>
    <p:option name="prefix" as="xs:string" select="'default'"/>
    <p:option name="debug" as="xs:string" select="'no'"/>
    <p:option name="debug-dir-uri" as="xs:string" select="'debug'"/>
    <p:option name="status-dir-uri" as="xs:string" select="''"/>
    <p:option name="fail-on-error" as="xs:string" select="'yes'"/>
    <p:option name="store-secondary" as="xs:string" select="'yes'"/>

    <p:variable name="mode-local" as="xs:string" select="local-name-from-QName($mode)"/>
    <p:variable name="debug-file-name" as="xs:string" select="concat($prefix, '.', $mode-local)"/>

    <p:variable name="merged-params" as="map(xs:QName, item()*)" select="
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
      <p:pipe step="xslt-mode" port="paths"/>
    </p:variable>

    <p:try name="try-xslt">
      <p:output port="result" primary="true" sequence="true">
        <p:pipe step="debug-result" port="result"/>
      </p:output>
      <p:output port="secondary" primary="false" sequence="true">
        <p:pipe step="run-xslt" port="secondary"/>
      </p:output>
      <p:output port="report" primary="false" sequence="true">
        <p:empty/>
      </p:output>

      <p:xslt name="run-xslt">
        <p:with-input port="source">
          <p:pipe step="xslt-mode" port="source"/>
        </p:with-input>
        <p:with-input port="stylesheet">
          <p:pipe step="xslt-mode" port="stylesheet"/>
        </p:with-input>
        <p:with-option name="initial-mode" select="$mode"/>
        <p:with-option name="parameters" select="$merged-params"/>
      </p:xslt>

      <p:choose name="maybe-store-secondary">
        <p:when test="$store-secondary = ('yes', 'true')">
          <p:output port="result" primary="true" sequence="true">
            <p:pipe step="run-xslt" port="result"/>
          </p:output>
          <p:for-each>
            <p:with-input>
              <p:pipe step="run-xslt" port="secondary"/>
            </p:with-input>
            <p:variable name="sec-uri" as="xs:string" select="string(base-uri(.))"/>
            <p:choose>
              <p:when test="normalize-space($sec-uri) ne ''">
                <p:store href="{$sec-uri}">
                  <p:with-option name="serialization"
                    select="map { 'method': if (ends-with($sec-uri, '.txt')) then 'text' else 'xml', 'indent': true(), 'encoding': 'utf-8' }"/>
                </p:store>
                <p:sink/>
              </p:when>
              <p:otherwise>
                <p:sink/>
              </p:otherwise>
            </p:choose>
          </p:for-each>
        </p:when>
        <p:otherwise>
          <p:output port="result" primary="true" sequence="true"/>
          <p:identity>
            <p:with-input>
              <p:pipe step="run-xslt" port="result"/>
            </p:with-input>
          </p:identity>
        </p:otherwise>
      </p:choose>

      <xml2tex:store-debug name="debug-result"
        pipeline-step="{$debug-file-name}"
        active="{$debug}"
        base-uri="{$debug-dir-uri}">
        <p:with-input port="source">
          <p:pipe step="maybe-store-secondary" port="result"/>
        </p:with-input>
      </xml2tex:store-debug>

      <p:catch name="catch">
        <p:output port="result" primary="true" sequence="true">
          <p:pipe step="recover-or-fail" port="result"/>
        </p:output>
        <p:output port="secondary" primary="false" sequence="true">
          <p:empty/>
        </p:output>
        <p:output port="report" primary="false" sequence="true">
          <p:pipe step="annotated-error" port="result"/>
        </p:output>

        <p:add-attribute name="add-family" match="/c:errors"
          attribute-name="tr:rule-family" attribute-value="Internal">
          <p:with-input port="source">
            <p:pipe step="catch" port="error"/>
          </p:with-input>
        </p:add-attribute>

        <p:add-attribute name="annotated-error" match="/c:errors/c:error[last()]"
          attribute-name="xml2tex:mode" attribute-value="{$mode-local}"/>

        <xml2tex:progress-msg file="{$debug-file-name}.error.txt"
          message="{string-join(/c:errors/c:error, '&#xa;')}"
          status-dir-uri="{$status-dir-uri}"/>

        <xml2tex:store-debug pipeline-step="{$debug-file-name}.ERROR"
          active="{$debug}" base-uri="{$debug-dir-uri}"/>

        <p:sink/>

        <p:choose name="recover-or-fail">
          <p:when test="$fail-on-error = ('yes', 'true')">
            <p:output port="result" primary="true" sequence="true"/>
            <p:error code="xml2tex:xslt-mode-failed"
              message="[FATAL ERROR]: XSLT mode '{$mode-local}' failed due to conversion errors.">
              <p:with-input>
                <p:pipe step="annotated-error" port="result"/>
              </p:with-input>
            </p:error>
          </p:when>
          <p:otherwise>
            <p:output port="result" primary="true" sequence="true"/>
            <p:identity message="[ERROR]: XSLT mode '{$mode-local}' failed; recovering with original input.">
              <p:with-input>
                <p:pipe step="xslt-mode" port="source"/>
              </p:with-input>
            </p:identity>
          </p:otherwise>
        </p:choose>
      </p:catch>
    </p:try>
  </p:declare-step>

  <p:declare-step type="xml2tex:normalize-calstables" name="normalize-calstables">
    <p:input port="source" primary="true"/>
    <p:output port="result" primary="true"/>

    <p:viewport match="//*:tgroup[not(ancestor::*:entry)]">
      <p:xslt name="normalize-calstables-xslt">
        <p:with-input port="stylesheet">
          <p:document href="http://transpect.io/xslt-util/calstable/xsl/call-normalize.xsl"/>
        </p:with-input>
      </p:xslt>
    </p:viewport>
  </p:declare-step>

  <p:declare-step type="xml2tex:resolve-nested-calstables" name="resolve-nested-calstables">
    <p:input port="source" primary="true"/>
    <p:output port="result" primary="true"/>

    <xml2tex:normalize-calstables name="normalize"/>

    <p:viewport match="*:tgroup[empty(ancestor::*:tgroup)]">
      <p:xslt>
        <p:with-input port="stylesheet">
          <p:document href="http://transpect.io/xslt-util/calstable/xsl/resolve-nested-tables.xsl"/>
        </p:with-input>
        <p:with-option name="initial-mode" select="QName('http://docs.oasis-open.org/ns/oasis-exchange/table', 'resolve-nested-tables')"/>
      </p:xslt>
    </p:viewport>
  </p:declare-step>

  <p:declare-step type="xml2tex:mml2tex" name="mml2tex">
    <p:documentation>
      Converts MathML equations into mml2tex processing instructions using the
      maintained mml-normalize and mml2tex XSLT stylesheets.
    </p:documentation>

    <p:input port="source" primary="true"/>
    <p:input port="paths" primary="false">
      <p:inline><c:param-set/></p:inline>
    </p:input>

    <p:output port="result" primary="true">
      <p:pipe step="debug-mml2tex" port="result"/>
    </p:output>
    <p:output port="xml-with-normalized-equations" primary="false">
      <p:pipe step="preprocess-output" port="result"/>
    </p:output>
    <p:output port="report" primary="false" sequence="true">
      <p:pipe step="preprocess-output" port="report"/>
      <p:pipe step="invoke-mml2tex" port="report"/>
    </p:output>

    <p:option name="preprocessing" as="xs:string" select="'yes'"/>
    <p:option name="debug" as="xs:string" select="'no'"/>
    <p:option name="debug-dir-uri" as="xs:string" select="'debug'"/>
    <p:option name="status-dir-uri" as="xs:string" select="''"/>
    <p:option name="fail-on-error" as="xs:string" select="'yes'"/>
    <p:option name="texmap-uri" as="xs:string" select="'../texmap/texmap.xml'"/>
    <p:option name="texmap-upgreek-uri" as="xs:string" select="'../texmap/texmap-upgreek.xml'"/>
    <p:option name="set-math-style" as="xs:string" select="'no'"/>
    <p:option name="always-use-left-right" as="xs:string" select="'no'"/>
    <p:option name="parameters" as="map(xs:QName, item()*)" select="map {}"/>

    <p:variable name="merged-params" as="map(xs:QName, item()*)" select="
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
      <p:pipe step="mml2tex" port="paths"/>
    </p:variable>

    <p:choose name="preprocess-output">
      <p:when test="$preprocessing eq 'yes'">
        <p:output port="result" primary="true">
          <p:pipe step="preprocess" port="result"/>
        </p:output>
        <p:output port="report" primary="false" sequence="true">
          <p:pipe step="grouping" port="report"/>
          <p:pipe step="preprocess" port="report"/>
        </p:output>

        <xml2tex:load-cascaded name="load-preprocess-mml-xsl"
          filename="mml-normalize/mml-normalize.xsl"
          fallback="http://transpect.io/mml-normalize/xsl/mml-normalize.xsl"
          debug="{$debug}" debug-dir-uri="{$debug-dir-uri}">
          <p:with-input port="paths">
            <p:pipe step="mml2tex" port="paths"/>
          </p:with-input>
          <p:with-option name="parameters" select="$merged-params"/>
        </xml2tex:load-cascaded>

        <xml2tex:xslt-mode name="grouping" prefix="mml2tex/01"
          debug="{$debug}" debug-dir-uri="{$debug-dir-uri}" status-dir-uri="{$status-dir-uri}"
          fail-on-error="{$fail-on-error}">
          <p:with-input port="source">
            <p:pipe step="mml2tex" port="source"/>
          </p:with-input>
          <p:with-input port="stylesheet">
            <p:pipe step="load-preprocess-mml-xsl" port="result"/>
          </p:with-input>
          <p:with-input port="paths">
            <p:pipe step="mml2tex" port="paths"/>
          </p:with-input>
          <p:with-option name="mode" select="QName('', 'mml2tex-grouping')"/>
          <p:with-option name="parameters" select="$merged-params"/>
        </xml2tex:xslt-mode>

        <xml2tex:xslt-mode name="preprocess" prefix="mml2tex/05"
          debug="{$debug}" debug-dir-uri="{$debug-dir-uri}" status-dir-uri="{$status-dir-uri}"
          fail-on-error="{$fail-on-error}">
          <p:with-input port="source">
            <p:pipe step="grouping" port="result"/>
          </p:with-input>
          <p:with-input port="stylesheet">
            <p:pipe step="load-preprocess-mml-xsl" port="result"/>
          </p:with-input>
          <p:with-input port="paths">
            <p:pipe step="mml2tex" port="paths"/>
          </p:with-input>
          <p:with-option name="mode" select="QName('', 'mml2tex-preprocess')"/>
          <p:with-option name="parameters" select="$merged-params"/>
        </xml2tex:xslt-mode>
      </p:when>
      <p:otherwise>
        <p:output port="result" primary="true"/>
        <p:output port="report" primary="false" sequence="true">
          <p:empty/>
        </p:output>
        <p:identity>
          <p:with-input>
            <p:pipe step="mml2tex" port="source"/>
          </p:with-input>
        </p:identity>
      </p:otherwise>
    </p:choose>

    <xml2tex:load-cascaded name="load-mml2tex"
      filename="mml2tex/load-mml2tex.xsl"
      fallback="http://transpect.io/mml2tex/xsl/invoke-mml2tex.xsl"
      debug="{$debug}" debug-dir-uri="{$debug-dir-uri}">
      <p:with-input port="paths">
        <p:pipe step="mml2tex" port="paths"/>
      </p:with-input>
      <p:with-option name="parameters" select="$merged-params"/>
    </xml2tex:load-cascaded>

    <p:try name="invoke-mml2tex">
      <p:output port="result" primary="true">
        <p:pipe step="invoke" port="result"/>
      </p:output>
      <p:output port="report" primary="false" sequence="true">
        <p:empty/>
      </p:output>

      <p:xslt name="invoke">
        <p:with-input port="source">
          <p:pipe step="preprocess-output" port="result"/>
        </p:with-input>
        <p:with-input port="stylesheet">
          <p:pipe step="load-mml2tex" port="result"/>
        </p:with-input>
        <p:with-option name="parameters" select="
          map:merge((
            $merged-params,
            map {
              QName('', 'texmap-uri'): $texmap-uri,
              QName('', 'texmap-upgreek-uri'): $texmap-upgreek-uri,
              QName('', 'debug'): '',
              QName('', 'debug-dir-uri'): '',
              QName('', 'fail-on-error'): $fail-on-error,
              QName('', 'set-math-style'): $set-math-style,
              QName('', 'always-use-left-right'): $always-use-left-right
            }
          ), map { 'duplicates': 'use-last' })
        "/>
      </p:xslt>

      <p:catch name="catch">
        <p:output port="result" primary="true">
          <p:pipe step="recover-or-fail-mml" port="result"/>
        </p:output>
        <p:output port="report" primary="false" sequence="true">
          <p:pipe step="catch" port="error"/>
        </p:output>

        <p:choose name="recover-or-fail-mml">
          <p:when test="$fail-on-error = ('yes', 'true')">
            <p:output port="result" primary="true"/>
            <p:error code="xml2tex:mml2tex-failed"
              message="[FATAL ERROR]: MathML-to-TeX conversion failed.">
              <p:with-input>
                <p:pipe step="catch" port="error"/>
              </p:with-input>
            </p:error>
          </p:when>
          <p:otherwise>
            <p:output port="result" primary="true"/>
            <p:identity message="[ERROR]: MathML-to-TeX conversion failed; recovering with normalized XML.">
              <p:with-input>
                <p:pipe step="preprocess-output" port="result"/>
              </p:with-input>
            </p:identity>
          </p:otherwise>
        </p:choose>
      </p:catch>
    </p:try>

    <xml2tex:store-debug name="debug-mml2tex"
      pipeline-step="mml2tex/10.mml2tex-main"
      active="{$debug}" base-uri="{$debug-dir-uri}">
      <p:with-input port="source">
        <p:pipe step="invoke-mml2tex" port="result"/>
      </p:with-input>
    </xml2tex:store-debug>
  </p:declare-step>

</p:library>
