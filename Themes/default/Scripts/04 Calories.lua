-- Helpers for showing calories burned (results screen, profile select).

-- Whole calories with thousands separators: 1234.6 -> "1,235".
function FormatCaloriesWhole(cals)
	local s = tostring(math.floor((cals or 0) + 0.5))
	local sign, digits = s:match("^(-?)(%d+)$")
	if not digits then
		return s
	end
	local grouped = digits:reverse():gsub("(%d%d%d)", "%1,"):reverse()
	grouped = grouped:gsub("^,", "")
	return sign .. grouped
end

-- One decimal place, for the small amounts burned in a single song.
function FormatCaloriesSong(cals)
	return string.format("%.1f", cals or 0)
end
