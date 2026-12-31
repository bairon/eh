async function drawGame(lobbyInfo) {
    if (!lobbyInfo) return;

    if (lobbyInfo.status === 'ONGOING') {
        $('#game-state-container').css('display', 'block');
        renderAncientPanel(lobbyInfo);

        // Clear and repopulate other investigators
        const $otherInvestigators = $('#other-investigators').empty();

        lobbyInfo.agents.forEach(agent => {
            if (agent.id !== userData.id && agent.investigatorId) {
                const investigatorImage = staticData[agent.investigatorId + '.image1'];
                $otherInvestigators.append(
                    $('<img>').addClass('other-investigator')
                        .attr('src', investigatorImage)
                        .attr('title', agent.name)
                );
            }
        });
    }

    if (lobbyInfo.agents) {
        renderInvestigatorProfile(lobbyInfo.agents);
    }
}

let currentInteractionLocation = '';

function renderAncientPanel(lobbyData) {
    const ancientId = lobbyData && lobbyData.ancientId ? lobbyData.ancientId : '';
    if (!ancientId) {
        $('#ancient-panel').hide();
        return;
    }
    const fullName = (staticData && staticData[ancientId + '.name']) ? staticData[ancientId + '.name'] : ancientId;
    const mid = Math.ceil(fullName.length / 2);
    const left = fullName.slice(0, mid).trimEnd();
    const right = fullName.slice(mid).trimStart();
    $('#ancient-name-left').text(left);
    $('#ancient-name-right').text(right);

    const mysteriesSolved = lobbyData.mysteriesSolved != null ? lobbyData.mysteriesSolved : 0;
    const elderTokens = lobbyData.elderTokens != null ? lobbyData.elderTokens : 0;
    $('#ancient-panel-progress').text('Mysteries solved: ' + mysteriesSolved + ' · Elder tokens: ' + elderTokens);

    const frontImage = staticData ? staticData[ancientId + '.image1'] : '';
    const backImage = staticData ? staticData[ancientId + '.image2'] : '';
    bindAncientTooltip('#ancient-name-left', frontImage);
    bindAncientTooltip('#ancient-name-right', backImage);
    $('#ancient-panel').show();
}

function bindAncientTooltip(selector, imagePath) {
    const $target = $(selector);
    $target.off('mouseenter mouseleave');
    if (!imagePath) {
        return;
    }
    $target.on('mouseenter', function (e) {
        const rect = e.currentTarget.getBoundingClientRect();
        const left = Math.round(rect.left);
        const top = Math.round(rect.bottom + 6);
        $('#ancient-image-tooltip').css({left: left + 'px', top: top + 'px'});
        $('#ancient-image-tooltip-img').attr('src', imagePath);
        $('#ancient-image-tooltip').show();
    });
    $target.on('mouseleave', function () {
        $('#ancient-image-tooltip').hide();
    });
}

function bindInvestigatorTooltip(selector, imagePath) {
    const $target = $(selector);
    $target.off('mouseenter mouseleave');
    if (!imagePath) {
        $('#investigator-image-tooltip').hide();
        return;
    }
    $target.on('mouseenter', function (e) {
        const rect = e.currentTarget.getBoundingClientRect();
        const left = Math.round(rect.left);
        const top = Math.round(rect.bottom + 6);
        $('#investigator-image-tooltip').css({left: left + 'px', top: top + 'px'});
        $('#investigator-image-tooltip-img').attr('src', imagePath);
        $('#investigator-image-tooltip').show();
    });
    $target.on('mouseleave', function () {
        $('#investigator-image-tooltip').hide();
    });
}

function updateGame(state) {
    if (!state) {
        return;
    }

    if (state.type === 'game_initialized') {
        renderInitialSetup(state);
        return;
    }

    if (state.type === 'interaction_request') {
        renderInteractionRequest(state);
        return;
    }

    if (state.type === 'state_update' && state.agents) {
        if (state.portals || state.clues) {
            renderInitialSetup(state);
        }
        renderInvestigatorProfile(state.agents);
        if (state.pendingInteraction) {
            renderInteractionRequest(state.pendingInteraction);
            return;
        }
    }

    // Hide interaction panel if regular state update arrives after action resolution.
    $('#interaction-panel').hide();
    currentInteractionLocation = '';
    if (state.agents) {
        renderInvestigatorProfile(state.agents);
    } else if (lobbyInfo && lobbyInfo.agents) {
        renderInvestigatorProfile(lobbyInfo.agents);
    }
}

function nameForLocationId(id) {
    if (!id) {
        return '';
    }
    return (typeof staticData !== 'undefined' && staticData[id + '.name']) ? staticData[id + '.name'] : id;
}

function t(key, fallback) {
    if (!key) {
        return fallback || '';
    }
    return (typeof staticData !== 'undefined' && staticData[key]) ? staticData[key] : (fallback || key);
}

function labelForOption(option) {
    if (option === 'CANCEL') {
        return t('interaction.option.cancel', 'Cancel');
    }
    const actionKeyMap = {
        MOVE: 'interaction.option.move',
        REST: 'interaction.option.rest',
        TRADE: 'interaction.option.trade',
        PREPARE_FOR_TRAVEL: 'interaction.option.prepareForTravel',
        ACQUIRE_ASSET: 'interaction.option.acquireAsset'
    };
    if (actionKeyMap[option]) {
        return t(actionKeyMap[option], option);
    }
    return nameForLocationId(option) || option;
}

function renderInitialSetup(payload) {
    const portals = payload.portals || [];
    const clues = payload.clues || [];
    const agents = payload.agents || [];

    const $sa = $('#setup-agents');
    $sa.empty();
    if (agents.length) {
        agents.forEach(ag => {
            const here = nameForLocationId(ag.location) || ag.location || '—';
            $sa.append(
                $('<div>').text(
                    (ag.nickname || ag.id) + ': ' + (ag.investigatorId || '') + ' — here ' + here
                )
            );
        });
    }

    const $portals = $('#setup-portals');
    $portals.empty();
    portals.forEach(portal => {
        const cityName = staticData[portal.cityId + '.name'] || portal.cityId;
        const $item = $('<div>').css({display: 'inline-flex', 'align-items': 'center'});
        const portalImage = resolvePortalImage(portal);
        if (portalImage) {
            $item.append(createPortalThumbnailWithPreview(portalImage, cityName));
        }
        $portals.append($item);
    });

    const $clues = $('#setup-clues');
    $clues.empty();
    clues.forEach(clue => {
        const cityName = staticData[clue.cityId + '.name'] || clue.cityId;
        const $item = $('<div>').css({display: 'inline-flex', 'align-items': 'center'});
        const clueImage = resolveClueImage(clue);
        if (clueImage) {
            $item.append(createThumbnailWithPreview(clueImage, cityName));
        }
        $clues.append($item);
    });

    $('#setup-panel').show();
    if (payload.agents) {
        renderInvestigatorProfile(payload.agents);
    }
}

function resolvePortalImage(portal) {
    if (!portal || !portal.faceImage) {
        return '';
    }
    if (portal.faceImage.startsWith('/assets/') || portal.faceImage.startsWith('assets/')) {
        return portal.faceImage;
    }
    // Backward compatibility: portal faceImage might contain staticData key.
    return staticData[portal.faceImage] || '';
}

function createPortalThumbnailWithPreview(imagePath, cityName) {
    return createThumbnailWithPreview(imagePath, cityName);
}

function resolveClueImage(clue) {
    if (!clue || !clue.faceImage) {
        return '';
    }
    if (clue.faceImage.startsWith('/assets/') || clue.faceImage.startsWith('assets/')) {
        return clue.faceImage;
    }
    return staticData[clue.faceImage] || '';
}

function createThumbnailWithPreview(imagePath, tooltipText) {
    const $wrapper = $('<div>').css({position: 'relative', display: 'inline-block'});
    const previewSize = 256;
    const $thumb = $('<img>')
        .attr('src', imagePath)
        .attr('alt', '')
        .attr('title', tooltipText || '')
        .css({
            width: '64px',
            height: '64px',
            objectFit: 'contain',
            cursor: 'zoom-in'
        });

    const $preview = $('<img>')
        .attr('src', imagePath)
        .attr('alt', '')
        .css({
            position: 'fixed',
            left: '-9999px',
            top: '-9999px',
            width: `${previewSize}px`,
            height: `${previewSize}px`,
            objectFit: 'contain',
            border: '1px solid #555',
            borderRadius: '4px',
            boxShadow: '0 4px 12px rgba(0,0,0,0.5)',
            backgroundColor: '#111',
            zIndex: '9999',
            display: 'none',
            pointerEvents: 'none'
        });

    $wrapper.on('mouseenter', function (e) {
        const rect = e.currentTarget.getBoundingClientRect();
        const left = Math.round(rect.right + 8);
        // Align preview bottom edge with thumbnail bottom edge.
        const top = Math.max(8, Math.round(rect.bottom - previewSize));
        $preview.css({left: `${left}px`, top: `${top}px`});
        $preview.show();
    });
    $wrapper.on('mouseleave', function () {
        $preview.hide();
    });

    $wrapper.append($thumb).append($preview);
    return $wrapper;
}

/**
 * Health/sanity and acquired travel tickets (virtual bank — decks not shown).
 * Tickets block only when there is at least one ticket.
 */
function renderInvestigatorProfile(agents) {
    if (typeof userData === 'undefined' || !userData.id || !agents || !agents.length) {
        $('#investigator-profile').hide();
        return;
    }
    const me = agents.find(ag => ag.id === userData.id);
    if (!me || !me.investigatorId) {
        $('#investigator-profile').hide();
        return;
    }
    const hLabel = (staticData && staticData.profileHealth) || 'Health';
    const sLabel = (staticData && staticData.profileSanity) || 'Sanity';
    const tLabel = (staticData && staticData.profileTickets) || 'Travel tickets';
    $('#investigator-profile-title').hide();
    const invName = (staticData && staticData[me.investigatorId + '.name']) || me.investigatorId;
    const mid = Math.ceil(invName.length / 2);
    const left = invName.slice(0, mid).trimEnd();
    const right = invName.slice(mid).trimStart();
    $('#investigator-name-left').text(left);
    $('#investigator-name-right').text(right);
    const invFrontImage = staticData ? staticData[me.investigatorId + '.image1'] : '';
    const invBackImage = staticData ? staticData[me.investigatorId + '.image2'] : '';
    bindInvestigatorTooltip('#investigator-name-left', invFrontImage);
    bindInvestigatorTooltip('#investigator-name-right', invBackImage);
    const maxH = me.maxHealth != null ? me.maxHealth : 0;
    const curH = me.currentHealth != null ? me.currentHealth : 0;
    const maxS = me.maxSanity != null ? me.maxSanity : 0;
    const curS = me.currentSanity != null ? me.currentSanity : 0;
    const locHintPrefix = t('interaction.location.hint', 'Location');
    const locPart = currentInteractionLocation ? ('  ·  ' + locHintPrefix + ': ' + nameForLocationId(currentInteractionLocation)) : '';
    $('#investigator-profile-stats').text(
        hLabel + ': ' + curH + ' / ' + maxH + '  ·  ' + sLabel + ': ' + curS + ' / ' + maxS + locPart
    );
    const tickets = me.tickets;
    if (tickets && tickets.length > 0) {
        const $ul = $('#investigator-profile-tickets').empty();
        tickets.forEach(tid => {
            $ul.append($('<li>').text(tid));
        });
        $('#investigator-profile-tickets-label').text(tLabel);
        $('#investigator-profile-tickets-wrap').show();
    } else {
        $('#investigator-profile-tickets-wrap').hide();
    }
    $('#investigator-profile').show();
}

function renderInteractionRequest(interaction) {
    if (!lobbyInfo || !lobbyInfo.id) {
        return;
    }

    // Show controls only for the current local player.
    if (interaction.agentId !== userData.id) {
        $('#interaction-panel').hide();
        return;
    }

    $('#interaction-title').hide();
    const locId = (interaction.context && interaction.context.locationId) ? interaction.context.locationId : interaction.location;
    currentInteractionLocation = locId || '';
    renderInvestigatorProfile(lobbyInfo && lobbyInfo.agents ? lobbyInfo.agents : []);
    $('#interaction-board-hint').hide();
    $('#interaction-prompt').hide();

    const $options = $('#interaction-options');
    $options.empty();

    (interaction.options || []).forEach(option => {
        const $button = $('<button>')
            .addClass('interaction-option-btn')
            .text(labelForOption(option))
            .on('click', function () {
                sendInteractionAnswer(interaction.interactionId, option);
                // Avoid duplicate clicks for the same interaction.
                $options.find('button').prop('disabled', true);
            });
        $options.append($button);
    });

    $('#interaction-panel').show();
}

function sendInteractionAnswer(interactionId, answer) {
    if (!stompClient || !stompClient.connected || !lobbyInfo?.id) {
        alert('Not connected to game server');
        return;
    }

    stompClient.send(`/app/topic/lobby/${lobbyInfo.id}/answer`, {}, JSON.stringify({
        interactionId: interactionId,
        answer: answer
    }));
}